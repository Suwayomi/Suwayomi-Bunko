/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.download.service.DownloadRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class ClearDownloadQueue(
    private val downloadRepository: DownloadRepository,
) {
    suspend fun await(): Result<Unit> = log.logged({ "Failed to clear download queue" }) { downloadRepository.clearDownloadQueue() }

    companion object {
        private val log = logging()
    }
}
