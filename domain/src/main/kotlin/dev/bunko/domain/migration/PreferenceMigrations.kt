/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.migration

import com.russhwolf.settings.Settings
import dev.bunko.core.prefs.SecretCipher
import dev.bunko.domain.migration.model.RevertedSetting
import dev.bunko.domain.migration.model.StoredSetting
import com.diamondedge.logging.logging
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.Json

object PreferenceMigrations {
    const val KEEP_CONVERTERS_FOR = 2

    val steps: List<MigrationStep> =
        listOf(
            MigrationStep(
                version = 13,
                converts = true,
                changes = V12.enums + V12.readerModeEnums + V12.collections + V12.secrets + V12.accents,
            ),
        )
}

class MigrationStep(
    val version: Int,
    val converts: Boolean,
    val changes: List<StoredChange>,
) {
    fun run(scope: MigrationScope) =
        changes.forEach {
            if (converts) it.convert(scope) else it.reset(scope)
        }
}

interface StoredChange {
    fun convert(scope: MigrationScope)

    fun reset(scope: MigrationScope)
}

class MigrationScope(
    private val stores: (String) -> Settings,
    val cipher: SecretCipher = SecretCipher.Keystore,
) {
    private val reverted = mutableListOf<RevertedSetting>()

    fun store(name: String): Settings = stores(name)

    fun revert(
        setting: StoredSetting,
        readerMode: String? = null,
    ) {
        val entry = RevertedSetting(setting, readerMode)
        if (entry !in reverted) reverted += entry
    }

    fun reverted(): List<RevertedSetting> = reverted.toList()
}

internal fun Settings.intOrNull(key: String): Int? =
    try {
        getIntOrNull(key)
    } catch (_: ClassCastException) {
        null
    }

internal fun Settings.longOrNull(key: String): Long? =
    try {
        getLongOrNull(key)
    } catch (_: ClassCastException) {
        null
    }

internal fun Settings.stringOrNull(key: String): String? =
    try {
        getStringOrNull(key)
    } catch (_: ClassCastException) {
        null
    }

internal fun Settings.booleanOrNull(key: String): Boolean? =
    try {
        getBooleanOrNull(key)
    } catch (_: ClassCastException) {
        null
    }

internal fun Settings.removeFlattened(key: String) {
    keys.filter { it.startsWith("$key.") }.forEach(::remove)
}

class EnumByName(
    private val store: String,
    private val key: String,
    private val names: List<String?>,
    private val setting: StoredSetting,
    private val readerMode: String? = null,
) : StoredChange {
    override fun convert(scope: MigrationScope) {
        val settings = scope.store(store)
        val index = settings.intOrNull(key) ?: return
        val name = names.getOrNull(index)
        if (name != null) {
            settings.putString(key, name)
        } else {
            settings.remove(key)
            scope.revert(setting, readerMode)
        }
    }

    override fun reset(scope: MigrationScope) {
        val settings = scope.store(store)
        if (settings.intOrNull(key) == null) return
        settings.remove(key)
        scope.revert(setting, readerMode)
    }
}

class FlattenedListToJson(
    private val store: String,
    private val key: String,
    private val setting: StoredSetting,
    private val element: (Settings, String) -> JsonElement?,
) : StoredChange {
    override fun convert(scope: MigrationScope) {
        val settings = scope.store(store)
        val size = settings.intOrNull("$key.size") ?: return
        val items = (0 until size).map { element(settings, "$key.$it") }
        settings.removeFlattened(key)
        if (items.all { it != null }) {
            settings.putString(key, JsonArray(items.filterNotNull()).toString())
        } else {
            settings.remove(key)
            scope.revert(setting)
        }
    }

    override fun reset(scope: MigrationScope) {
        val settings = scope.store(store)
        if (settings.intOrNull("$key.size") == null) return
        settings.removeFlattened(key)
        scope.revert(setting)
    }
}

class EncryptSecret(
    private val store: String,
    private val key: String,
    private val setting: StoredSetting,
) : StoredChange {
    private fun encrypted(
        scope: MigrationScope,
        value: String,
    ) = runCatching { scope.cipher.decrypt(value) }.isSuccess

    override fun convert(scope: MigrationScope) {
        val settings = scope.store(store)
        val value = settings.stringOrNull(key)?.takeIf { it.isNotEmpty() } ?: return
        if (encrypted(scope, value)) return
        runCatching { scope.cipher.encrypt(value) }
            .onSuccess { settings.putString(key, it) }
            .onFailure {
                log.warn(it) { "Can't encrypt $store/$key, signing out" }
                settings.remove(key)
                scope.revert(setting)
            }
    }

    override fun reset(scope: MigrationScope) {
        val settings = scope.store(store)
        val value = settings.stringOrNull(key)?.takeIf { it.isNotEmpty() } ?: return
        if (encrypted(scope, value)) return
        settings.remove(key)
        scope.revert(setting)
    }

    private companion object {
        val log = logging()
    }
}

internal object V12 {
    val FILTER_STATE = listOf("IGNORED", "INCLUDED", "EXCLUDED")
    val LIBRARY_SORT =
        listOf(
            "ALPHABETICAL",
            "UNREAD",
            "DATE_ADDED",
            "LAST_READ",
            "LATEST_CHAPTER",
            "LATEST_FETCHED",
            "LAST_UPDATE_CHECK",
            "TOTAL_CHAPTERS",
            "DOWNLOADED",
        )
    val DISPLAY_MODE = listOf("CompactGrid", "ComfortableGrid", "CoverOnlyGrid", "List")
    val THEME_MODE = listOf("System", "Light", "Dark")

    val START_SCREEN = listOf("Library", "Updates", "Schedule", "Sources", "Extensions")
    val DIRECTION = listOf("Down", "Left", "Right", "Up")
    val IMAGE_SCALE = listOf("FitScreen", "Stretch", "FitWidth", "FitHeight", "OriginalSize", "SmartFit")
    val NAVIGATION_MODE =
        listOf("Disabled", "LNavigation", "KindlishNavigation", "EdgeNavigation", "RightAndLeftNavigation")
    val DISCORD_STATUS = listOf("Online", "Idle", "Dnd")
    val PROXY = listOf("NO_PROXY", "HTTP_PROXY", "SOCKS_PROXY")
    val AUTH = listOf("NONE", "BASIC", null, "SIMPLE", "UI")
    val TAPPING_INVERT_MODE = listOf("NONE", "HORIZONTAL", "VERTICAL", "BOTH")
    val READER_BACKGROUND = listOf("Black", "Gray", "White", "System")
    val IMAGE_SAVE_TARGET = listOf("Ask", "Phone", "Server")
    val CHAPTER_SORT = listOf("SOURCE", "NUMBER", "UPLOAD_DATE", "ALPHABETICAL")
    val CHAPTER_DISPLAY = listOf("NAME", "NUMBER")

    val DEFAULT_READER_MODES = listOf("RTL", "LTR", "Vertical", "Continues Vertical", "Long Strip")

    val enums: List<StoredChange> =
        listOf(
            EnumByName("library", "filter_downloaded", FILTER_STATE, StoredSetting.LibraryFilterDownloaded),
            EnumByName("library", "filter_unread", FILTER_STATE, StoredSetting.LibraryFilterUnread),
            EnumByName("library", "filter_completed", FILTER_STATE, StoredSetting.LibraryFilterCompleted),
            EnumByName("library", "filter_started", FILTER_STATE, StoredSetting.LibraryFilterStarted),
            EnumByName("library", "filter_bookmarked", FILTER_STATE, StoredSetting.LibraryFilterBookmarked),
            EnumByName("library", "sort_mode", LIBRARY_SORT, StoredSetting.LibrarySort),
            EnumByName("library", "display_mode", DISPLAY_MODE, StoredSetting.LibraryDisplayMode),
            EnumByName("ui", "theme_mode", THEME_MODE, StoredSetting.ThemeMode),
            EnumByName("ui", "start_screen", START_SCREEN, StoredSetting.StartScreen),
            EnumByName("discord", "status", DISCORD_STATUS, StoredSetting.DiscordStatus),
            EnumByName("server", "proxy", PROXY, StoredSetting.ServerProxy),
            EnumByName("server", "auth", AUTH, StoredSetting.ServerAuth),
            EnumByName("reader", "tapping_invert_mode", TAPPING_INVERT_MODE, StoredSetting.ReaderTapInvert),
            EnumByName("reader", "background", READER_BACKGROUND, StoredSetting.ReaderBackground),
            EnumByName("reader", "image_save_target", IMAGE_SAVE_TARGET, StoredSetting.ReaderImageSaveTarget),
            EnumByName("catalog", "display_mode", DISPLAY_MODE, StoredSetting.SourcesDisplayMode),
        )

    val readerModeEnums: List<StoredChange> =
        listOf(
            ReaderModeEnums("direction", DIRECTION, StoredSetting.ReaderModeDirection),
            ReaderModeEnums("image_scale", IMAGE_SCALE, StoredSetting.ReaderModeImageScale),
            ReaderModeEnums("navigation", NAVIGATION_MODE, StoredSetting.ReaderModeNavigation),
        )

    val collections: List<StoredChange> =
        listOf(
            FlattenedListToJson("reader", "modes", StoredSetting.ReaderModes) { settings, key ->
                settings.stringOrNull(key)?.let(::JsonPrimitive)
            },
            FlattenedListToJson("catalog", "migration_sources", StoredSetting.MigrationSources) { settings, key ->
                settings.longOrNull(key)?.let(::JsonPrimitive)
            },
            ChapterListDefaultsToJson,
        )

    val secrets: List<StoredChange> =
        listOf(
            EncryptSecret("server", "auth_password", StoredSetting.ServerSignIn),
            EncryptSecret("user", "simple_password", StoredSetting.ServerSignIn),
            EncryptSecret("user", "simple_session", StoredSetting.ServerSignIn),
            EncryptSecret("user", "ui_access_token", StoredSetting.ServerSignIn),
            EncryptSecret("user", "ui_refresh_token", StoredSetting.ServerSignIn),
        )

    val PRESET_ACCENTS: Map<Int, List<Int>> =
        mapOf(
            1 to opaque(0x0057CE, 0x0057CE, 0x006E17),
            3 to opaque(0xAEC6FF, 0xAEC6FF, 0x7ADC77),
            31 to opaque(0x6B4E3D, 0x8A6A4F, 0xC0392B),
            32 to opaque(0xE3C3A8, 0xD9BFA3, 0xFF8A73),
            33 to opaque(0x4A6B2A, 0x5D7A45, 0x8E4A5C),
            34 to opaque(0xB4D68C, 0xA9C48F, 0xF0B3C2),
            35 to opaque(0xA23B6E, 0x8C5A74, 0x9A5B00),
            36 to opaque(0xFFB1D3, 0xE6BFD2, 0xFFC86B),
            37 to opaque(0x2F428F, 0x4A5A99, 0x8A5F0A),
            38 to opaque(0xB3C3FF, 0xBEC6EA, 0xF2C14E),
            39 to opaque(0x7A5A0E, 0x6E6455, 0x2E7D6B),
            40 to opaque(0xE9C46A, 0xCFC3A8, 0x7FD1BA),
            41 to opaque(0xA01386, 0x6C3BAA, 0x00788F),
            42 to opaque(0xFF6FD8, 0xB79CFF, 0x4DE3FF),
            43 to opaque(0x1C1C1C, 0x4A4A4A, 0xC8102E),
            44 to opaque(0xEDEDED, 0xBDBDBD, 0xFF6B6B),
            45 to opaque(0xB8432F, 0xA35A4A, 0x006A71),
            46 to opaque(0xFF9E87, 0xF0B9AC, 0x6ADBE3),
        )

    const val DEFAULT_LIGHT_THEME = 1
    const val DEFAULT_DARK_THEME = 3

    private fun opaque(vararg rgb: Int): List<Int> = rgb.map { (0xFF shl 24) or it }

    val accents: List<StoredChange> = listOf(PresetAccentCopies)

    fun readerModes(scope: MigrationScope): List<String> {
        val reader = scope.store("reader")
        reader.intOrNull("modes.size")?.let { size ->
            return (0 until size).mapNotNull { reader.stringOrNull("modes.$it") }
        }
        reader.stringOrNull("modes")?.let { text ->
            return runCatching { Json.parseToJsonElement(text).jsonArray.map { it.jsonPrimitive.content } }
                .getOrDefault(DEFAULT_READER_MODES)
        }
        return DEFAULT_READER_MODES
    }

    class ReaderModeEnums(
        private val key: String,
        private val names: List<String>,
        private val setting: StoredSetting,
    ) : StoredChange {
        private fun each(scope: MigrationScope) =
            readerModes(scope).map { mode -> EnumByName("reader_$mode", key, names, setting, mode) }

        override fun convert(scope: MigrationScope) = each(scope).forEach { it.convert(scope) }

        override fun reset(scope: MigrationScope) = each(scope).forEach { it.reset(scope) }
    }

    object ChapterListDefaultsToJson : StoredChange {
        private const val KEY = "chapter_list_defaults"

        private fun flattened(settings: Settings) = settings.keys.any { it.startsWith("$KEY.") }

        override fun convert(scope: MigrationScope) {
            val settings = scope.store("library")
            if (!flattened(settings)) return
            var lost = false

            fun enum(
                field: String,
                names: List<String>,
            ): JsonElement? {
                val index = settings.intOrNull("$KEY.$field") ?: return null
                return names.getOrNull(index)?.let(::JsonPrimitive) ?: null.also { lost = true }
            }
            val fields = buildMap {
                enum("unread", FILTER_STATE)?.let { put("unread", it) }
                enum("downloaded", FILTER_STATE)?.let { put("downloaded", it) }
                enum("bookmarked", FILTER_STATE)?.let { put("bookmarked", it) }
                settings.intOrNull("$KEY.excludedScanlators.size")?.let { size ->
                    val names = (0 until size).mapNotNull { settings.stringOrNull("$KEY.excludedScanlators.$it") }
                    put("excludedScanlators", JsonArray(names.map(::JsonPrimitive)))
                }
                enum("sort", CHAPTER_SORT)?.let { put("sort", it) }
                settings.booleanOrNull("$KEY.descending")?.let { put("descending", JsonPrimitive(it)) }
                enum("display", CHAPTER_DISPLAY)?.let { put("display", it) }
            }
            settings.removeFlattened(KEY)
            settings.putString(KEY, JsonObject(fields).toString())
            if (lost) scope.revert(StoredSetting.ChapterListDefaults)
        }

        override fun reset(scope: MigrationScope) {
            val settings = scope.store("library")
            if (!flattened(settings)) return
            settings.removeFlattened(KEY)
            scope.revert(StoredSetting.ChapterListDefaults)
        }
    }

    object PresetAccentCopies : StoredChange {
        private class Side(
            val themeKey: String,
            val defaultTheme: Int,
            val accentKeys: List<String>,
        )

        private val sides =
            listOf(
                Side("theme_light", DEFAULT_LIGHT_THEME, listOf("color_primary_light", "color_secondary_light", "color_tertiary_light")),
                Side("theme_dark", DEFAULT_DARK_THEME, listOf("color_primary_dark", "color_secondary_dark", "color_tertiary_dark")),
            )

        private fun copies(settings: Settings): List<String> =
            sides.flatMap { side ->
                val id = settings.intOrNull(side.themeKey)?.takeIf { it != 0 } ?: side.defaultTheme
                val preset = PRESET_ACCENTS[id] ?: return@flatMap emptyList()
                side.accentKeys.filterIndexed { i, key -> settings.intOrNull(key) == preset[i] }
            }

        override fun convert(scope: MigrationScope) {
            val settings = scope.store("ui")
            copies(settings).forEach(settings::remove)
        }

        override fun reset(scope: MigrationScope) {
            val settings = scope.store("ui")
            val found = copies(settings)
            if (found.isEmpty()) return
            found.forEach(settings::remove)
            scope.revert(StoredSetting.ThemeColors)
        }
    }
}
