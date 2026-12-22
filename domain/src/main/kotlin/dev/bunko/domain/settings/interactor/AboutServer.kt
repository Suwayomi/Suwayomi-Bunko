/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.settings.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.settings.model.About
import dev.bunko.domain.settings.service.SettingsRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class AboutServer(
    private val settingsRepository: SettingsRepository,
) {
    suspend fun await(): Result<About> = log.logged({ "Failed to get server information" }) { settingsRepository.aboutServer() }

    companion object {
        private val log = logging()
    }
}
