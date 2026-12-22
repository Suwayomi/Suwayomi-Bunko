/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.settings.service

import dev.bunko.domain.settings.model.About
import dev.bunko.domain.settings.model.SetSettingsInput
import dev.bunko.domain.settings.model.Settings

interface SettingsRepository {
    suspend fun getSettings(): Settings

    suspend fun setSettings(input: SetSettingsInput): Settings

    suspend fun aboutServer(): About

    suspend fun clearServerCache(
        pages: Boolean,
        thumbnails: Boolean,
    )
}
