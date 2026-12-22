/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

fun <T> CoroutineScope.stateFrom(
    vararg sources: StateFlow<*>,
    started: SharingStarted = SharingStarted.WhileSubscribed(5_000),
    build: () -> T,
): StateFlow<T> = merge(*sources).map { build() }.stateIn(this, started, build())
