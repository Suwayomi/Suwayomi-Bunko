/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class AddMangaToLibrary(
    private val libraryRepository: LibraryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaId: Long): Result<Unit> = log.logged({ "Failed to add $mangaId to library" }) { add(mangaId) }

    suspend fun await(manga: Manga): Result<Unit> =
        log.logged({ "Failed to add ${manga.title}(${manga.id}) to library" }) { add(manga.id) }

    private suspend fun add(mangaId: Long) {
        libraryRepository.addMangaToLibrary(mangaId)
        serverListeners.updateManga(mangaId)
    }

    companion object {
        private val log = logging()
    }
}
