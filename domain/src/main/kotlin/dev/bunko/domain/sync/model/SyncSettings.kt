/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync.model

import kotlin.time.Duration

data class SyncSettings(
    val enabled: Boolean,
    val host: String,
    val apiKey: String,
    val interval: Duration,
    val manga: Boolean,
    val chapters: Boolean,
    val categories: Boolean,
    val history: Boolean,
    val tracking: Boolean,
) {
    val isConfigured: Boolean
        get() = enabled && host.isNotBlank() && apiKey.isNotBlank()
}
