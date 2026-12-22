/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.prefs

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal class StandardPreference<T>(
    private val store: StandardPreferenceStore,
    private val key: String,
    private val defaultValue: T,
    private val adapter: Adapter<T>,
) : Preference<T> {
    private val preferences: Settings get() = store.settings

    override fun key(): String = key

    override fun get(): T =
        if (isSet()) {
            adapter.get(key, preferences)
        } else {
            defaultValue
        }

    override fun set(value: T) {
        adapter.set(key, value, preferences)
    }

    override fun isSet(): Boolean = adapter.isSet(preferences, key)

    override fun delete() {
        adapter.delete(key, preferences)
    }

    override fun defaultValue(): T = defaultValue

    override fun values(): Flow<T> =
        store.changed(key)
            .map { get() }
            .distinctUntilChanged()

    override fun changes(): Flow<T> = values().drop(1)

    override fun stateIn(scope: CoroutineScope): StateFlow<T> = values().stateIn(scope, SharingStarted.Eagerly, get())
}
