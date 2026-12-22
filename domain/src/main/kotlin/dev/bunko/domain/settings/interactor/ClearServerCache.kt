/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.settings.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.settings.service.SettingsRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class ClearServerCache(
    private val settingsRepository: SettingsRepository,
) {
    suspend fun await(
        pages: Boolean,
        thumbnails: Boolean,
    ): Result<Unit> = log.logged({ "Failed to clear server cache" }) { settingsRepository.clearServerCache(pages, thumbnails) }

    companion object {
        private val log = logging()
    }
}
