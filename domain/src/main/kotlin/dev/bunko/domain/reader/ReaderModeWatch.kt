/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.reader

import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.getAsFlow
import dev.bunko.domain.reader.service.ReaderModePreferences
import dev.bunko.domain.reader.service.ReaderPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

class ReaderModeWatch(
    private val readerPreferences: ReaderPreferences,
    private val scope: CoroutineScope,
    private val mode: StateFlow<String> = readerPreferences.mode().stateIn(scope),
) {
    val direction = watch(ReaderModePreferences::direction)
    val continuous = watch(ReaderModePreferences::continuous)
    val padding = watch(ReaderModePreferences::padding)
    val imageScale = watch(ReaderModePreferences::imageScale)
    val fitSize = watch(ReaderModePreferences::fitSize)
    val maxSize = watch(ReaderModePreferences::maxSize)
    val navigationMode = watch(ReaderModePreferences::navigationMode)

    private fun <T> watch(preference: ReaderModePreferences.() -> Preference<T>): StateFlow<T> =
        mode.flatMapLatest { readerPreferences.getMode(it).preference().getAsFlow() }
            .stateIn(scope, SharingStarted.Eagerly, readerPreferences.getMode(mode.value).preference().get())
}
