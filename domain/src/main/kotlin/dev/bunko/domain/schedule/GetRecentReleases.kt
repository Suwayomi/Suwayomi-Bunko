/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.schedule

import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.base.logged
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject
import kotlin.time.Clock

@Inject
class GetRecentReleases(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(): Result<List<ReleaseHistory>> =
        log.logged({ "Failed to get recent releases" }) {
            libraryRepository.getReleaseHistory(Clock.System.now().toEpochMilliseconds() - WINDOW.inWholeMilliseconds)
        }

    companion object {
        private val log = logging()
        val WINDOW = QUIET_AFTER
    }
}
