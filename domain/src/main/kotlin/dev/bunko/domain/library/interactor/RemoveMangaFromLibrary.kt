/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.library.service.LibraryRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class RemoveMangaFromLibrary(
    private val libraryRepository: LibraryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaIds: List<Long>): Result<Unit> {
        if (mangaIds.isEmpty()) return Result.success(Unit)
        return log.logged({ "Failed to remove $mangaIds from library" }) {
            libraryRepository.removeMangaFromLibrary(mangaIds)
            serverListeners.updateManga(mangaIds)
        }
    }

    companion object {
        private val log = logging()
    }
}
