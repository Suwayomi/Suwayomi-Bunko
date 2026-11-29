/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.interactor

import com.diamondedge.logging.logging
import dev.bunko.core.di.AppScope
import dev.bunko.core.lang.throwIfCancellation
import dev.bunko.domain.category.interactor.GetMangaCategories
import dev.bunko.domain.chapter.interactor.DeleteChapterDownload
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.withoutExcludedScanlators
import dev.bunko.domain.download.service.DownloadPreferences
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.source.model.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import me.tatarka.inject.annotations.Inject
import kotlin.time.Duration.Companion.seconds

@AppScope
@Inject
class AutoDeleteDownloads(
    private val downloadPreferences: DownloadPreferences,
    private val getManga: GetManga,
    private val getChapters: GetChapters,
    private val getMangaCategories: GetMangaCategories,
    private val deleteChapterDownload: DeleteChapterDownload,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private var readerChapter: Long? = null
    private var readerChanges = 0
    private val heldUntilReaderLeaves = mutableMapOf<Long, Long>()

    init {
        scope.launch {
            for (request in requests) {
                runCatching { handle(request) }
                    .throwIfCancellation()
                    .onFailure { log.warn(it) { "Automatic download deletion failed for $request" } }
            }
        }
    }

    fun onReaderRead(
        mangaId: Long,
        chapterId: Long,
    ) {
        if (mangaId < 0 || downloadPreferences.deleteAfterReading().get() <= 0) return
        requests.trySend(Request.ReaderRead(mangaId, chapterId))
    }

    suspend fun unreadBeforeMarking(
        mangaIds: Collection<Long>,
        chapterIds: Collection<Long>,
    ): Set<Long> {
        if (chapterIds.isEmpty() || !downloadPreferences.deleteAfterMarkedRead().get()) return emptySet()
        val ids = chapterIds.toSet()
        val lookups = Semaphore(LOOKUP_PARALLELISM)
        val unread = withTimeoutOrNull(LOOKUP_TIMEOUT) {
            mangaIds.filter { it >= 0 }.distinct()
                .map { async { lookups.withPermit { getChapters.await(it).orEmpty() } } }
                .awaitAll()
                .flatten()
                .filter { it.id in ids && !it.read && it.downloaded }
                .mapTo(HashSet()) { it.id }
        }
        if (unread == null) log.warn { "Chapter lookup before marking read timed out, nothing will be auto-deleted" }
        return unread.orEmpty()
    }

    fun onMarkedRead(
        mangaIds: Collection<Long>,
        chapterIds: Collection<Long>,
    ) {
        if (chapterIds.isEmpty() || !downloadPreferences.deleteAfterMarkedRead().get()) return
        val ids = chapterIds.toSet()
        mangaIds.filter { it >= 0 }.distinct().forEach { requests.trySend(Request.MarkedRead(it, ids)) }
    }

    fun setReaderChapter(chapterId: Long) {
        requests.trySend(Request.ReaderAt(chapterId))
    }

    fun readerClosed(recreating: Boolean) {
        requests.trySend(Request.ReaderAt(null, recreating))
    }

    private suspend fun handle(request: Request) {
        when (request) {
            is Request.ReaderAt -> {
                val token = ++readerChanges
                if (request.chapterId == null && request.recreating) {
                    scope.launch {
                        delay(CLOSE_GRACE)
                        requests.send(Request.ReaderClosed(token))
                    }
                } else {
                    readerChapter = request.chapterId
                    releaseChaptersReaderLeft()
                }
            }

            is Request.ReaderClosed -> {
                if (request.token != readerChanges) return
                readerChapter = null
                releaseChaptersReaderLeft()
            }

            is Request.ReaderRead -> {
                val slot = downloadPreferences.deleteAfterReading().get()
                if (slot <= 0) return
                delete(request.mangaId) { chapters, options ->
                    listOfNotNull(chapters.nthToLastRead(request.chapterId, slot, options))
                }
            }

            is Request.MarkedRead -> {
                if (!downloadPreferences.deleteAfterMarkedRead().get()) return
                delete(request.mangaId) { chapters, _ -> chapters.filter { it.id in request.chapterIds } }
            }
        }
    }

    private suspend fun releaseChaptersReaderLeft() {
        val released = heldUntilReaderLeaves.filterKeys { it != readerChapter }
        if (released.isEmpty()) return
        released.keys.forEach(heldUntilReaderLeaves::remove)
        if (downloadPreferences.deleteAfterReading().get() <= 0 && !downloadPreferences.deleteAfterMarkedRead().get()) return
        released.entries
            .groupBy({ it.value }, { it.key })
            .forEach { (mangaId, ids) -> delete(mangaId) { chapters, _ -> chapters.filter { it.id in ids } } }
    }

    private suspend fun delete(
        mangaId: Long,
        select: (List<Chapter>, ChapterListOptions?) -> List<Chapter>,
    ) {
        val manga = getManga.await(mangaId) ?: return
        if (manga.sourceId == Source.LOCAL_SOURCE_ID || isExcluded(mangaId)) return
        val chapters = getChapters.await(mangaId) ?: return
        val allowBookmarked = downloadPreferences.deleteBookmarked().get()
        val (hold, now) = select(chapters, manga.meta.chapterOptions)
            .filter { it.read && it.downloaded && (allowBookmarked || !it.bookmarked) }
            .partition { it.id == readerChapter }
        hold.forEach { heldUntilReaderLeaves[it.id] = mangaId }
        if (now.isEmpty()) return
        log.info { "Deleting read downloads ${now.map { it.id }} of manga $mangaId" }
        deleteChapterDownload.await(now)
    }

    private suspend fun isExcluded(mangaId: Long): Boolean {
        val excluded = downloadPreferences.deleteExcludedCategories().get().mapNotNullTo(HashSet()) { it.toLongOrNull() }
        if (excluded.isEmpty()) return false
        val categories = getMangaCategories.await(mangaId) ?: return true
        return categories.map { it.id }.ifEmpty { listOf(DEFAULT_CATEGORY) }.any { it in excluded }
    }

    private sealed interface Request {
        data class ReaderAt(val chapterId: Long?, val recreating: Boolean = false) : Request

        data class ReaderClosed(val token: Int) : Request

        data class ReaderRead(val mangaId: Long, val chapterId: Long) : Request

        data class MarkedRead(val mangaId: Long, val chapterIds: Set<Long>) : Request
    }

    private companion object {
        const val DEFAULT_CATEGORY = 0L
        val LOOKUP_TIMEOUT = 5.seconds
        const val LOOKUP_PARALLELISM = 4
        val CLOSE_GRACE = 15.seconds
        val log = logging()
    }
}

internal fun List<Chapter>.nthToLastRead(
    finished: Long,
    slot: Int,
    options: ChapterListOptions?,
): Chapter? {
    if (slot <= 0) return null
    val visible = options?.let { withoutExcludedScanlators(it).mapTo(HashSet()) { chapter -> chapter.id } }
    val order = filter { it.id == finished || visible == null || it.id in visible }.sortedBy { it.index }
    val position = order.indexOfFirst { it.id == finished }
    if (position < 0) return null
    return order.getOrNull(position - (slot - 1))
}
