/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetLibraryManga(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(): Result<List<Manga>> = log.logged({ "Failed to get library manga" }) { libraryRepository.getLibraryManga() }

    companion object {
        private val log = logging()
    }
}
