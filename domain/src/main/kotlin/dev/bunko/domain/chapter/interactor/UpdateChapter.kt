/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.download.interactor.AutoDeleteDownloads
import dev.bunko.domain.track.interactor.SyncTrackProgress
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import me.tatarka.inject.annotations.Inject
import kotlin.jvm.JvmName

@Inject
class UpdateChapter(
    private val chapterRepository: ChapterRepository,
    private val serverListeners: ServerListeners,
    private val syncTrackProgress: SyncTrackProgress,
    private val autoDeleteDownloads: AutoDeleteDownloads,
) {
    suspend fun await(
        chapterIds: List<Long>,
        mangaIds: List<Long>,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
        onError: suspend (Throwable) -> Unit = {},
    ) = markByHand(chapterIds, mangaIds, bookmarked, read, lastPageRead) {
        autoDeleteDownloads.unreadBeforeMarking(mangaIds, chapterIds)
    }.collectReporting(onError) { "Failed to update chapters $chapterIds" }

    @JvmName("awaitChapters")
    suspend fun await(
        chapters: List<Chapter>,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
        onError: suspend (Throwable) -> Unit = {},
    ) = markByHand(chapters.map { it.id }, chapters.map { it.mangaId }.distinct(), bookmarked, read, lastPageRead) {
        chapters.filterNot { it.read }.map { it.id }
    }.collectReporting(onError) { "Failed to update chapters ${chapters.joinToString { it.id.toString() }}" }

    fun asFlow(
        chapterId: Long,
        mangaId: Long,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
        fromReader: Boolean = false,
    ) = flow {
        val unreadBefore = if (read == true && !fromReader) {
            autoDeleteDownloads.unreadBeforeMarking(listOf(mangaId), listOf(chapterId))
        } else {
            emptySet()
        }
        val update = chapterRepository.updateChapter(chapterId, bookmarked, read, lastPageRead).onEach {
            onStored(listOf(mangaId), read) {
                if (fromReader) {
                    autoDeleteDownloads.onReaderRead(mangaId, chapterId)
                } else {
                    autoDeleteDownloads.onMarkedRead(listOf(mangaId), unreadBefore)
                }
            }
        }
        emitAll(update)
    }

    private fun markByHand(
        chapterIds: List<Long>,
        mangaIds: List<Long>,
        bookmarked: Boolean?,
        read: Boolean?,
        lastPageRead: Int?,
        unreadBefore: suspend () -> Collection<Long>,
    ) = flow {
        val unread = if (read == true) unreadBefore() else emptySet()
        val update = chapterRepository.updateChapters(chapterIds, bookmarked, read, lastPageRead).onEach {
            onStored(mangaIds, read) { autoDeleteDownloads.onMarkedRead(mangaIds, unread) }
        }
        emitAll(update)
    }

    private fun onStored(
        mangaIds: List<Long>,
        read: Boolean?,
        onRead: () -> Unit,
    ) {
        serverListeners.updateManga(mangaIds)
        if (read == true) {
            syncTrackProgress.request(mangaIds)
            onRead()
        }
    }

    private suspend fun Flow<*>.collectReporting(
        onError: suspend (Throwable) -> Unit,
        message: () -> String,
    ) = catch {
        onError(it)
        log.warn(it) { message() }
    }.collect()

    companion object {
        private val log = logging()
    }
}
