/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync.interactor

import com.diamondedge.logging.logging
import dev.bunko.domain.base.logged
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.service.SyncRepository
import me.tatarka.inject.annotations.Inject

@Inject
class StartSync(
    private val syncRepository: SyncRepository,
) {
    suspend fun await(): Result<StartSyncResult?> = log.logged({ "Failed to start a sync" }) { syncRepository.start() }

    private companion object {
        private val log = logging()
    }
}
