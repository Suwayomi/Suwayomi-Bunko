/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.prefs

import com.russhwolf.settings.Settings
import com.russhwolf.settings.serialization.decodeValue
import com.russhwolf.settings.serialization.encodeValue
import com.russhwolf.settings.serialization.removeValue
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

interface Adapter<T> {
    fun get(
        key: String,
        preferences: Settings,
    ): T

    fun set(
        key: String,
        value: T,
        editor: Settings,
    )

    fun isSet(
        preferences: Settings,
        key: String,
    ): Boolean = preferences.hasKey(key)

    fun delete(
        key: String,
        preferences: Settings,
    ) = preferences.remove(key)
}

internal object StringAdapter : Adapter<String> {
    override fun get(
        key: String,
        preferences: Settings,
    ): String {
        return preferences.getString(key, "")
    }

    override fun set(
        key: String,
        value: String,
        editor: Settings,
    ) {
        editor.putString(key, value)
    }
}

internal object LongAdapter : Adapter<Long> {
    override fun get(
        key: String,
        preferences: Settings,
    ): Long = preferences.getLong(key, 0)

    override fun set(
        key: String,
        value: Long,
        editor: Settings,
    ) {
        editor.putLong(key, value)
    }
}

internal object IntAdapter : Adapter<Int> {
    override fun get(
        key: String,
        preferences: Settings,
    ): Int = preferences.getInt(key, 0)

    override fun set(
        key: String,
        value: Int,
        editor: Settings,
    ) {
        editor.putInt(key, value)
    }
}

internal object FloatAdapter : Adapter<Float> {
    override fun get(
        key: String,
        preferences: Settings,
    ): Float = preferences.getFloat(key, 0f)

    override fun set(
        key: String,
        value: Float,
        editor: Settings,
    ) {
        editor.putFloat(key, value)
    }
}

internal object BooleanAdapter : Adapter<Boolean> {
    override fun get(
        key: String,
        preferences: Settings,
    ): Boolean = preferences.getBoolean(key, false)

    override fun set(
        key: String,
        value: Boolean,
        editor: Settings,
    ) {
        editor.putBoolean(key, value)
    }
}

internal object StringSetAdapter : Adapter<Set<String>> {
    private val serializer = SetSerializer(String.serializer())

    override fun get(
        key: String,
        preferences: Settings,
    ): Set<String> {
        return preferences.decodeValue(serializer, key, emptySet())
    }

    override fun set(
        key: String,
        value: Set<String>,
        editor: Settings,
    ) {
        editor.encodeValue(serializer, key, value)
    }

    override fun isSet(
        preferences: Settings,
        key: String,
    ): Boolean = preferences.hasKey("$key.size")

    override fun delete(
        key: String,
        preferences: Settings,
    ) = preferences.removeValue(serializer, key)
}

internal class JsonObjectAdapter<T>(
    private val defaultValue: T,
    private val serializer: KSerializer<T>,
    serializersModule: SerializersModule = EmptySerializersModule(),
) : Adapter<T> {
    private val json = Json {
        this.serializersModule = serializersModule
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun get(
        key: String,
        preferences: Settings,
    ): T {
        val text = preferences.getStringOrNullSafe(key) ?: return defaultValue
        return try {
            json.decodeFromString(serializer, text)
        } catch (_: SerializationException) {
            defaultValue
        } catch (_: IllegalArgumentException) {
            defaultValue
        }
    }

    override fun set(
        key: String,
        value: T,
        editor: Settings,
    ) {
        editor.putString(key, json.encodeToString(serializer, value))
    }
}

internal class EnumAdapter<T : Enum<T>>(
    private val defaultValue: T,
    serializer: KSerializer<T>,
) : Adapter<T> {
    private val byName: Map<String, T>
    private val nameOf: Map<T, String>

    init {
        val descriptor = serializer.descriptor
        byName = (0 until descriptor.elementsCount).associate { index ->
            val name = descriptor.getElementName(index)
            name to Json.decodeFromString(serializer, Json.encodeToString(String.serializer(), name))
        }
        nameOf = byName.entries.associate { (name, value) -> value to name }
    }

    override fun get(
        key: String,
        preferences: Settings,
    ): T = preferences.getStringOrNullSafe(key)?.let(byName::get) ?: defaultValue

    override fun set(
        key: String,
        value: T,
        editor: Settings,
    ) {
        editor.putString(key, nameOf.getValue(value))
    }
}

internal fun Settings.getStringOrNullSafe(key: String): String? =
    try {
        getStringOrNull(key)
    } catch (_: ClassCastException) {
        null
    }
