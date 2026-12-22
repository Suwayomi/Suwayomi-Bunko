/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync.service

import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncSettings
import dev.bunko.domain.sync.model.SyncStatus

interface SyncRepository {
    suspend fun getSettings(): SyncSettings

    suspend fun setSettings(
        before: SyncSettings,
        after: SyncSettings,
    ): SyncSettings

    suspend fun lastStatus(): SyncStatus?

    suspend fun start(): StartSyncResult?
}
