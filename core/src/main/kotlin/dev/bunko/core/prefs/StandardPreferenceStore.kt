/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.prefs

import android.content.SharedPreferences
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.modules.SerializersModule
import java.util.concurrent.ConcurrentHashMap

class StandardPreferenceStore(
    sharedPreferences: SharedPreferences,
) : PreferenceStore,
    SharedPreferences.OnSharedPreferenceChangeListener {
    val settings: Settings = SharedPreferencesSettings(sharedPreferences)

    private val counters = ConcurrentHashMap<String, MutableStateFlow<Int>>()

    init {
        sharedPreferences.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences?,
        key: String?,
    ) {
        if (key == null) {
            counters.values.forEach { counter -> counter.update { it + 1 } }
        } else {
            counters[key.substringBefore('.')]?.update { it + 1 }
        }
    }

    internal fun changed(key: String): StateFlow<Int> = counters.getOrPut(key) { MutableStateFlow(0) }

    private fun <T> preference(
        key: String,
        defaultValue: T,
        adapter: Adapter<T>,
    ): Preference<T> = StandardPreference(this, key, defaultValue, adapter)

    override fun getString(
        key: String,
        defaultValue: String,
    ): Preference<String> = preference(key, defaultValue, StringAdapter)

    override fun getLong(
        key: String,
        defaultValue: Long,
    ): Preference<Long> = preference(key, defaultValue, LongAdapter)

    override fun getInt(
        key: String,
        defaultValue: Int,
    ): Preference<Int> = preference(key, defaultValue, IntAdapter)

    override fun getFloat(
        key: String,
        defaultValue: Float,
    ): Preference<Float> = preference(key, defaultValue, FloatAdapter)

    override fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Preference<Boolean> = preference(key, defaultValue, BooleanAdapter)

    override fun getStringSet(
        key: String,
        defaultValue: Set<String>,
    ): Preference<Set<String>> = preference(key, defaultValue, StringSetAdapter)

    override fun <T> getJsonObject(
        key: String,
        defaultValue: T,
        serializer: KSerializer<T>,
        serializersModule: SerializersModule,
    ): Preference<T> = preference(key, defaultValue, JsonObjectAdapter(defaultValue, serializer, serializersModule))

    override fun <T : Enum<T>> getEnum(
        key: String,
        defaultValue: T,
        serializer: KSerializer<T>,
    ): Preference<T> = preference(key, defaultValue, EnumAdapter(defaultValue, serializer))
}
