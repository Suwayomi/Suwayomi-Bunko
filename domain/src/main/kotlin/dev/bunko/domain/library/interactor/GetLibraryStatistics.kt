/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.library.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.library.model.LibraryStatistics
import dev.bunko.domain.library.service.LibraryRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetLibraryStatistics(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(): Result<LibraryStatistics> =
        log.logged({ "Failed to get library statistics" }) { libraryRepository.getStatistics() }

    companion object {
        private val log = logging()
    }
}
