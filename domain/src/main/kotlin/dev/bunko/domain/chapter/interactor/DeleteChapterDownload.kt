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
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class DeleteChapterDownload(
    private val chapterRepository: ChapterRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(
        chapterId: Long,
        mangaId: Long?,
    ): Result<Unit> =
        log.logged({ "Failed to delete chapter download for $chapterId" }) {
            chapterRepository.deleteDownloadedChapter(chapterId)
            serverListeners.updateManga(mangaId ?: -1)
        }

    @JvmName("awaitChapter")
    suspend fun await(chapter: Chapter): Result<Unit> =
        log.logged({ "Failed to delete chapter download for ${chapter.index} of ${chapter.mangaId}" }) {
            chapterRepository.deleteDownloadedChapter(chapter.id)
            serverListeners.updateManga(chapter.mangaId)
        }

    suspend fun await(
        chapterIds: List<Long>,
        mangaIds: List<Long>?,
    ): Result<Unit> =
        log.logged({ "Failed to delete chapter download for $chapterIds" }) {
            chapterRepository.deleteDownloadedChapters(chapterIds)
            serverListeners.updateManga(mangaIds.orEmpty())
        }

    @JvmName("awaitChapters")
    suspend fun await(chapters: List<Chapter>): Result<Unit> =
        log.logged({ "Failed to delete chapter download for ${chapters.joinToString { it.id.toString() }}" }) {
            chapterRepository.deleteDownloadedChapters(chapters.map { it.id })
            serverListeners.updateManga(chapters.map { it.mangaId })
        }

    companion object {
        private val log = logging()
    }
}
