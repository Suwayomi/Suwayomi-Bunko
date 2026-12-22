/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.service.MangaRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class RefreshManga(
    private val mangaRepository: MangaRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaId: Long): Result<Manga> = log.logged({ "Failed to refresh manga $mangaId" }) { refresh(mangaId) }

    suspend fun await(manga: Manga): Result<Manga> =
        log.logged({ "Failed to refresh manga ${manga.title}(${manga.id})" }) { refresh(manga.id) }

    private suspend fun refresh(mangaId: Long): Manga = mangaRepository.refreshManga(mangaId).also { serverListeners.updateManga(mangaId) }

    companion object {
        private val log = logging()
    }
}
