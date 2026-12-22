/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.interactor

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class UpdateChapterMeta(
    private val chapterRepository: ChapterRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(
        chapter: Chapter,
        pageOffset: Int = chapter.meta.bunkoPageOffset,
    ): Result<Unit> =
        if (pageOffset == chapter.meta.bunkoPageOffset) {
            Result.success(Unit)
        } else {
            log.logged({ "Failed to update ${chapter.name}(${chapter.index}) meta" }) { save(chapter.id, chapter.mangaId, pageOffset) }
        }

    suspend fun await(
        chapterId: Long,
        mangaId: Long,
        pageOffset: Int,
    ): Result<Unit> = log.logged({ "Failed to update chapter $chapterId meta" }) { save(chapterId, mangaId, pageOffset) }

    private suspend fun save(
        chapterId: Long,
        mangaId: Long,
        pageOffset: Int,
    ) {
        chapterRepository.updateChapterMeta(chapterId, MetaKey.PageOffset, pageOffset.toString())
        serverListeners.updateManga(mangaId)
    }

    companion object {
        private val log = logging()
    }
}
