/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.download.interactor.AutoDeleteDownloads
import dev.bunko.domain.track.interactor.SyncTrackProgress
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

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
    ): Result<Unit> =
        log.logged({ "Failed to update chapters $chapterIds" }) {
            markByHand(chapterIds, mangaIds, bookmarked, read, lastPageRead) {
                autoDeleteDownloads.unreadBeforeMarking(mangaIds, chapterIds)
            }
        }

    @JvmName("awaitChapters")
    suspend fun await(
        chapters: List<Chapter>,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
    ): Result<Unit> =
        log.logged({ "Failed to update chapters ${chapters.joinToString { it.id.toString() }}" }) {
            markByHand(chapters.map { it.id }, chapters.map { it.mangaId }.distinct(), bookmarked, read, lastPageRead) {
                chapters.filterNot { it.read }.map { it.id }
            }
        }

    suspend fun await(
        chapterId: Long,
        mangaId: Long,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
        fromReader: Boolean = false,
    ): Result<Unit> =
        log.logged({ "Failed to update chapter $chapterId" }) {
            val unreadBefore = if (read == true && !fromReader) {
                autoDeleteDownloads.unreadBeforeMarking(listOf(mangaId), listOf(chapterId))
            } else {
                emptySet()
            }
            val tracked = chapterRepository.updateChapter(chapterId, bookmarked, read, lastPageRead)
            onStored(listOf(mangaId), read, tracked) {
                if (fromReader) {
                    autoDeleteDownloads.onReaderRead(mangaId, chapterId)
                } else {
                    autoDeleteDownloads.onMarkedRead(listOf(mangaId), unreadBefore)
                }
            }
        }

    private suspend fun markByHand(
        chapterIds: List<Long>,
        mangaIds: List<Long>,
        bookmarked: Boolean?,
        read: Boolean?,
        lastPageRead: Int?,
        unreadBefore: suspend () -> Collection<Long>,
    ) {
        val unread = if (read == true) unreadBefore() else emptySet()
        val tracked = chapterRepository.updateChapters(chapterIds, bookmarked, read, lastPageRead)
        onStored(mangaIds, read, tracked) { autoDeleteDownloads.onMarkedRead(mangaIds, unread) }
    }

    private fun onStored(
        mangaIds: List<Long>,
        read: Boolean?,
        tracked: Set<Long>,
        onRead: () -> Unit,
    ) {
        serverListeners.updateManga(mangaIds)
        if (read == true) {
            syncTrackProgress.request(tracked)
            onRead()
        }
    }

    companion object {
        private val log = logging()
    }
}
