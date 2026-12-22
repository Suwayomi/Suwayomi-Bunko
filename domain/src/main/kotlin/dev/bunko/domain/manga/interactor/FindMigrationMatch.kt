/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import com.diamondedge.logging.logging
import dev.bunko.core.lang.throwIfCancellation
import dev.bunko.domain.base.logged
import dev.bunko.domain.chapter.interactor.RefreshChapters
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.interactor.GetSearchManga
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.tatarka.inject.annotations.Inject
import java.text.Normalizer

data class MigrationMatch(
    val manga: Manga,
    val chapterCount: Int,
    val latestChapter: Float?,
    val latestUpload: Long?,
)

@Inject
class FindMigrationMatch(
    private val getSearchManga: GetSearchManga,
    private val refreshChapters: RefreshChapters,
) {
    suspend fun await(
        manga: Manga,
        sourceIds: List<Long>,
        keywords: String = "",
        byChapterNumber: Boolean = false,
    ): Result<MigrationMatch?> =
        log.logged({ "Failed to find a migration match for ${manga.title}(${manga.id})" }) {
            find(manga, sourceIds.distinct().filter { it != manga.sourceId }, keywords, byChapterNumber)
        }

    private suspend fun find(
        manga: Manga,
        sourceIds: List<Long>,
        keywords: String,
        byChapterNumber: Boolean,
    ): MigrationMatch? = coroutineScope {
        val queries = searchQueries(manga.title, keywords)
        val title = titleKey(manga.title)
        val permits = Semaphore(PARALLEL_SOURCES)
        val searches = sourceIds.map { sourceId ->
            async { permits.withPermit { runCatching { candidate(sourceId, queries, title) }.throwIfCancellation() } }
        }
        var best: MigrationMatch? = null
        var failure: Throwable? = null
        for (search in searches) {
            val next = search.await().getOrElse {
                if (failure == null) failure = it
                null
            } ?: continue
            if (!byChapterNumber) {
                searches.forEach { it.cancel() }
                return@coroutineScope next
            }
            best = moreChapters(best, next)
        }
        best ?: failure?.let { throw it }
    }

    private suspend fun candidate(
        sourceId: Long,
        queries: List<String>,
        title: TitleKey,
    ): MigrationMatch? = bestMatch(sourceId, queries, title)?.let { withChapters(it) }

    private suspend fun bestMatch(
        sourceId: Long,
        queries: List<String>,
        title: TitleKey,
    ): Manga? {
        for (query in queries) {
            val page = getSearchManga.await(sourceId, query, 1, null).getOrThrow()
            page.mangaList
                .map { it to score(title, titleKey(it.title)) }
                .filter { (_, score) -> score >= THRESHOLD }
                .maxByOrNull { (_, score) -> score }
                ?.let { return it.first }
        }
        return null
    }

    private suspend fun withChapters(manga: Manga): MigrationMatch {
        val chapters = refreshChapters.await(manga.id).getOrThrow()
        return MigrationMatch(
            manga = manga,
            chapterCount = chapters.size,
            latestChapter = chapters.filter { it.chapterNumber >= 0f }.maxOfOrNull { it.chapterNumber },
            latestUpload = chapters.maxOfOrNull { it.uploadDate }?.takeIf { it > 0 },
        )
    }

    private fun moreChapters(
        best: MigrationMatch?,
        next: MigrationMatch,
    ): MigrationMatch = if (best == null || rank.compare(next, best) > 0) next else best

    internal data class TitleKey(
        val literal: String,
        val full: String,
        val main: String,
    )

    internal companion object {
        private val log = logging()
        private const val PARALLEL_SOURCES = 3
        private val rank = compareBy<MigrationMatch>({ it.latestChapter ?: -1f }, { it.latestUpload ?: 0L })
        internal const val THRESHOLD = 0.8f
        internal const val BRACKET_WEIGHT = 0.95f
        internal const val SUBTITLE_WEIGHT = 0.9f
        private const val OPENERS = "([{【〔〖"
        private const val CLOSERS = ")]}】〕〗"
        private val subtitleMarks = listOf(": ", " - ", " – ", " — ", "~", "〜")
        private val diacritics = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val separators = Regex("[^\\p{L}\\p{M}\\p{N}]+")
        internal val spaces = Regex("[\\t\\n\\u000B\\f\\r\\p{Z}]+")
        private val word = Regex("[\\p{L}\\p{N}]")

        internal fun withoutBrackets(text: String): String {
            val out = StringBuilder(text.length)
            var depth = 0
            var start = 0
            text.forEach { c ->
                when {
                    c in OPENERS -> {
                        if (depth == 0) start = out.length
                        depth++
                        out.append(c)
                    }
                    c in CLOSERS && depth > 0 -> {
                        depth--
                        out.append(c)
                        if (depth == 0) {
                            out.setLength(start)
                            out.append(' ')
                        }
                    }
                    else -> out.append(c)
                }
            }
            return out.toString()
        }

        internal fun clean(title: String): String {
            val folded = Normalizer.normalize(title, Normalizer.Form.NFKC)
            val bare = withoutBrackets(folded)
            val kept = if (word.containsMatchIn(bare)) bare else folded
            return kept.split(spaces).filter { it.isNotEmpty() }.joinToString(" ")
        }

        internal fun mainTitle(clean: String): String? {
            val at =
                subtitleMarks.mapNotNull { mark -> clean.indexOf(mark).takeIf { it >= 0 } }.minOrNull() ?: return null
            val head = clean.substring(0, at).trimEnd(' ')
            return head.takeIf { word.containsMatchIn(it) }
        }

        internal fun key(text: String): String =
            Normalizer
                .normalize(
                    Normalizer.normalize(text, Normalizer.Form.NFKD).replace(diacritics, ""),
                    Normalizer.Form.NFKC,
                )
                .lowercase()
                .replace(separators, " ")
                .trim()

        internal fun titleKey(title: String): TitleKey {
            val clean = clean(title)
            val full = key(clean)
            return TitleKey(literal = key(title), full = full, main = mainTitle(clean)?.let(::key) ?: full)
        }

        internal fun searchQueries(
            title: String,
            keywords: String,
        ): List<String> {
            val clean = clean(title)
            return listOfNotNull(clean, mainTitle(clean)).map { "$it $keywords".trim() }.distinct()
        }

        internal fun score(
            a: TitleKey,
            b: TitleKey,
        ): Float {
            if (a.literal.isEmpty() || b.literal.isEmpty()) return 0f
            return maxOf(
                similarity(a.literal, b.literal),
                BRACKET_WEIGHT * similarity(a.full, b.full),
                SUBTITLE_WEIGHT * similarity(a.main, b.main),
            )
        }

        internal fun similarity(
            a: String,
            b: String,
        ): Float {
            if (a == b) return 1f
            val x = a.codePoints().toArray()
            val y = b.codePoints().toArray()
            return 1f - distance(x, y).toFloat() / maxOf(x.size, y.size)
        }

        private fun distance(
            a: IntArray,
            b: IntArray,
        ): Int {
            var previous = IntArray(b.size + 1) { it }
            var current = IntArray(b.size + 1)
            a.forEachIndexed { i, x ->
                current[0] = i + 1
                b.forEachIndexed { j, y ->
                    current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + if (x == y) 0 else 1)
                }
                previous = current.also { current = previous }
            }
            return previous[b.size]
        }
    }
}
