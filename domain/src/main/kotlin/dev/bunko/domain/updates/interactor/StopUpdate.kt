/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.updates.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.updates.service.UpdatesRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class StopUpdate(
    private val updatesRepository: UpdatesRepository,
) {
    suspend fun await(): Result<Unit> = log.logged({ "Failed to stop the library update" }) { updatesRepository.stopUpdate() }

    companion object {
        private val log = logging()
    }
}
