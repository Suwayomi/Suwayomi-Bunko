/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.util.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

@Composable
fun <T> rememberLastKept(
    value: T,
    keep: (T) -> Boolean,
): T {
    val last = remember { LastKept(value) }
    SideEffect { if (keep(value)) last.value = value }
    return if (keep(value)) value else last.value
}

private class LastKept<T>(
    var value: T,
)
