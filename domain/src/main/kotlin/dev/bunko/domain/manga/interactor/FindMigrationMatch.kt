/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import dev.bunko.domain.chapter.interactor.RefreshChapters
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.interactor.GetSearchManga
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    ): MigrationMatch? {
        val query = "${manga.title} $keywords".trim()
        val title = normalize(manga.title)
        val sources = sourceIds.distinct().filter { it != manga.sourceId }
        return if (byChapterNumber) {
            mostChapters(sources, query, title)
        } else {
            sources.firstNotNullOfOrNull { sourceId -> bestMatch(sourceId, query, title)?.let { withChapters(it) } }
        }
    }

    private suspend fun mostChapters(
        sourceIds: List<Long>,
        query: String,
        title: String,
    ): MigrationMatch? = coroutineScope {
        val semaphore = Semaphore(PARALLEL_SOURCES)
        sourceIds
            .map { sourceId -> async { semaphore.withPermit { bestMatch(sourceId, query, title)?.let { withChapters(it) } } } }
            .awaitAll()
            .filterNotNull()
            .maxWithOrNull(compareBy<MigrationMatch>({ it.latestChapter ?: -1f }, { it.latestUpload ?: 0L }))
    }

    private suspend fun bestMatch(
        sourceId: Long,
        query: String,
        title: String,
    ): Manga? =
        getSearchManga.await(sourceId, query, 1, null)
            ?.mangaList
            ?.map { it to similarity(title, normalize(it.title)) }
            ?.filter { (_, score) -> score >= THRESHOLD }
            ?.maxByOrNull { (_, score) -> score }
            ?.first

    private suspend fun withChapters(manga: Manga): MigrationMatch? =
        refreshChapters.await(manga.id)?.let { chapters ->
            MigrationMatch(
                manga = manga,
                chapterCount = chapters.size,
                latestChapter = chapters.filter { it.chapterNumber >= 0f }.maxOfOrNull { it.chapterNumber },
                latestUpload = chapters.maxOfOrNull { it.uploadDate }?.takeIf { it > 0 },
            )
        }

    private companion object {
        const val PARALLEL_SOURCES = 3
        const val THRESHOLD = 0.8f
        val diacritics = Regex("\\p{InCombiningDiacriticalMarks}+")
        val separators = Regex("[^\\p{L}\\p{N}]+")

        fun normalize(title: String): String =
            Normalizer.normalize(title, Normalizer.Form.NFD)
                .replace(diacritics, "")
                .lowercase()
                .replace(separators, " ")
                .trim()

        fun similarity(
            a: String,
            b: String,
        ): Float = if (a == b) 1f else 1f - distance(a, b).toFloat() / maxOf(a.length, b.length)

        fun distance(
            a: String,
            b: String,
        ): Int {
            var previous = IntArray(b.length + 1) { it }
            var current = IntArray(b.length + 1)
            a.forEachIndexed { i, x ->
                current[0] = i + 1
                b.forEachIndexed { j, y ->
                    current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, previous[j] + if (x == y) 0 else 1)
                }
                previous = current.also { current = previous }
            }
            return previous[b.length]
        }
    }
}
