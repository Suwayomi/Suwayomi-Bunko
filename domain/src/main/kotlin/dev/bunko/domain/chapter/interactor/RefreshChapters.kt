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
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class RefreshChapters(
    private val chapterRepository: ChapterRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaId: Long): Result<List<Chapter>> =
        log.logged({ "Failed to refresh chapters for $mangaId" }) { refresh(mangaId) }

    suspend fun await(manga: Manga): Result<List<Chapter>> =
        log.logged({ "Failed to refresh chapters for ${manga.title}(${manga.id})" }) { refresh(manga.id) }

    private suspend fun refresh(mangaId: Long): List<Chapter> =
        chapterRepository.fetchChapters(mangaId).also { serverListeners.updateManga(mangaId) }

    companion object {
        private val log = logging()
    }
}
