/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.schedule

import dev.bunko.domain.library.service.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import me.tatarka.inject.annotations.Inject
import kotlin.time.Clock

@Inject
class GetRecentReleases(
    private val libraryRepository: LibraryRepository,
) {
    suspend fun await(): Result<List<ReleaseHistory>> =
        try {
            val since = Clock.System.now().toEpochMilliseconds() - WINDOW.inWholeMilliseconds
            Result.success(libraryRepository.getReleaseHistory(since).first())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    companion object {
        val WINDOW = QUIET_AFTER
    }
}
