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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import me.tatarka.inject.annotations.Inject

@Inject
class GetManga(
    private val mangaRepository: MangaRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaId: Long): Result<Manga> =
        log.logged({ "Failed to get manga $mangaId" }) { mangaRepository.getManga(mangaId).first() }

    suspend fun await(manga: Manga): Result<Manga> =
        log.logged({ "Failed to get manga ${manga.title}(${manga.id})" }) { mangaRepository.getManga(manga.id).first() }

    fun asFlow(
        mangaId: Long,
        cacheFirst: Boolean = false,
    ): Flow<Manga> =
        serverListeners.combineMangaUpdates(
            mangaRepository.getManga(mangaId),
            cached = if (cacheFirst) mangaRepository.getManga(mangaId, cacheFirst = true) else null,
        ) { mangaId in it }

    fun asFlow(manga: Manga): Flow<Manga> = asFlow(manga.id)

    companion object {
        private val log = logging()
    }
}
