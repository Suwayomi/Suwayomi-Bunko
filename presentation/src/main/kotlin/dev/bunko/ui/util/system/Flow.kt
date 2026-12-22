/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.util.system

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlin.time.Duration

internal suspend fun <T> StateFlow<T>.saveThrottled(
    gap: Duration,
    save: (T) -> Unit,
) = drop(1).collect {
    save(it)
    delay(gap)
}
