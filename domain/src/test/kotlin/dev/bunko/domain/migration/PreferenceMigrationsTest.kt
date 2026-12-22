/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

@file:OptIn(ExperimentalSettingsApi::class, ExperimentalSerializationApi::class)

package dev.bunko.domain.migration

import com.russhwolf.settings.ExperimentalSettingsApi
import com.russhwolf.settings.serialization.encodeValue
import dev.bunko.core.prefs.AesGcmCipher
import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.domain.BuildConfig
import dev.bunko.domain.chapter.model.ChapterDisplay
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.ChapterSort
import dev.bunko.domain.discord.model.DiscordStatus
import dev.bunko.domain.discord.service.DiscordPreferences
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.library.model.FilterState
import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.domain.migration.interactor.RunMigrations
import dev.bunko.domain.migration.model.RevertedSetting
import dev.bunko.domain.migration.model.StoredSetting
import dev.bunko.domain.migration.service.MigrationPreferences
import dev.bunko.domain.prefs.testCipher
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageSaveTarget
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.domain.reader.service.ReaderPreferences
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.domain.ui.model.StartScreen
import dev.bunko.domain.ui.model.ThemeMode
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.domain.user.service.UserPreferences
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PreferenceMigrationsTest {
    private lateinit var factory: PreferenceStoreFactory
    private val cipher = testCipher()

    @Before
    fun setUp() {
        factory = PreferenceStoreFactory(RuntimeEnvironment.getApplication())
    }

    private fun <T> seed(
        store: String,
        key: String,
        serializer: KSerializer<T>,
        value: T,
    ) = factory.settings(store).encodeValue(serializer, key, value)

    private val library get() = LibraryPreferences(factory.create("library"))
    private val ui get() = UiPreferences(factory.create("ui"))
    private val reader get() = ReaderPreferences(factory.create("reader")) { factory.create("reader", it) }
    private val discord get() = DiscordPreferences(factory.create("discord"))
    private val server get() = ServerPreferences(factory.create("server"), cipher)
    private val user get() = UserPreferences(factory.create("user"), cipher)
    private val catalog get() = CatalogPreferences(factory.create("catalog"))
    private val migration get() = MigrationPreferences(factory.create("migration"))

    private fun migrate(current: Int = 13) = RunMigrations(migration, factory).runMigrations(current = current, cipher = cipher)

    private val credentials =
        mapOf(
            ("server" to "auth_password") to "basic-pass",
            ("user" to "simple_password") to "simple-pass",
            ("user" to "simple_session") to "node0abc.node0",
            ("user" to "ui_access_token") to "eyJhbGciOiJIUzI1NiJ9.access.sig",
            ("user" to "ui_refresh_token") to "eyJhbGciOiJIUzI1NiJ9.refresh.sig",
        )

    private fun seedCredentials() = credentials.forEach { (at, value) -> factory.settings(at.first).putString(at.second, value) }

    private val chapterDefaults =
        ChapterListOptions(
            unread = FilterState.INCLUDED,
            downloaded = FilterState.EXCLUDED,
            bookmarked = FilterState.INCLUDED,
            sort = ChapterSort.ALPHABETICAL,
            descending = false,
            display = ChapterDisplay.NUMBER,
        )

    private fun seedV121() {
        seed("library", "filter_downloaded", FilterState.serializer(), FilterState.INCLUDED)
        seed("library", "filter_unread", FilterState.serializer(), FilterState.EXCLUDED)
        seed("library", "filter_completed", FilterState.serializer(), FilterState.INCLUDED)
        seed("library", "filter_started", FilterState.serializer(), FilterState.EXCLUDED)
        seed("library", "filter_bookmarked", FilterState.serializer(), FilterState.INCLUDED)
        seed("library", "sort_mode", Sort.serializer(), Sort.DOWNLOADED)
        seed("library", "display_mode", DisplayMode.serializer(), DisplayMode.List)
        seed("library", "chapter_list_defaults", ChapterListOptions.serializer(), chapterDefaults)
        factory.settings("library").putInt("grid_size", 200)
        factory.settings("library").putBoolean("sort_ascending", false)

        seed("ui", "theme_mode", ThemeMode.serializer(), ThemeMode.Dark)
        seed("ui", "start_screen", StartScreen.serializer(), StartScreen.History)
        factory.settings("ui").putInt("theme_light", 33)
        factory.settings("ui").putString("language", "de")
        factory.settings("ui").putInt("color_primary_light", 0xFF4A6B2A.toInt())
        factory.settings("ui").putInt("color_secondary_light", 0xFF5D7A45.toInt())
        factory.settings("ui").putInt("color_tertiary_light", PICKED_TERTIARY)
        factory.settings("ui").putInt("color_primary_dark", 0xFFAEC6FF.toInt())
        factory.settings("ui").putInt("color_tertiary_dark", 0xFF7ADC77.toInt())

        seed("reader", "tapping_invert_mode", TappingInvertMode.serializer(), TappingInvertMode.BOTH)
        seed("reader", "background", ReaderBackground.serializer(), ReaderBackground.System)
        seed("reader", "image_save_target", ImageSaveTarget.serializer(), ImageSaveTarget.Server)
        seed("reader", "modes", ListSerializer(String.serializer()), listOf("RTL", "Long Strip", "My mode"))
        factory.settings("reader").putString("mode", "My mode")
        factory.settings("reader").putInt("preload", 3)
        seed("reader_RTL", "direction", Direction.serializer(), Direction.Up)
        seed("reader_RTL", "image_scale", ImageScale.serializer(), ImageScale.SmartFit)
        seed("reader_RTL", "navigation", NavigationMode.serializer(), NavigationMode.EdgeNavigation)
        seed("reader_Long Strip", "navigation", NavigationMode.serializer(), NavigationMode.Disabled)
        seed("reader_My mode", "direction", Direction.serializer(), Direction.Left)
        seed("reader_My mode", "image_scale", ImageScale.serializer(), ImageScale.OriginalSize)
        seed("reader_My mode", "navigation", NavigationMode.serializer(), NavigationMode.KindlishNavigation)
        factory.settings("reader_My mode").putInt("padding", 12)

        seed("discord", "status", DiscordStatus.serializer(), DiscordStatus.Dnd)
        factory.settings("discord").putBoolean("enabled", true)

        seed("server", "proxy", Proxy.serializer(), Proxy.SOCKS_PROXY)
        factory.settings("server").putInt("auth", V12.AUTH.indexOf("UI"))
        factory.settings("server").putString("server_url", "https://example.org")
        factory.settings("server").putInt("server_port", 443)
        factory.settings("server").putString("proxy_socks_host", "proxy.lan")
        factory.settings("server").putString("auth_username", "sora")
        factory.settings("user").putString("simple_username", "sora")
        seedCredentials()

        seed("catalog", "display_mode", DisplayMode.serializer(), DisplayMode.ComfortableGrid)
        seed("catalog", "migration_sources", ListSerializer(Long.serializer()), listOf(5L, 9_007_199_254_740_993L))
        seed("catalog", "enabled_langs", SetSerializer(String.serializer()), setOf("en", "ja"))

        factory.settings("migration").putInt("version", 12)
        factory.settings("migration").putInt("app_version", 12)
    }

    @Test
    fun `every setting of a 1_2_1 install survives`() {
        seedV121()
        assertEquals(12, migrate())

        with(library) {
            assertEquals(FilterState.INCLUDED, filterDownloaded().get())
            assertEquals(FilterState.EXCLUDED, filterUnread().get())
            assertEquals(FilterState.INCLUDED, filterCompleted().get())
            assertEquals(FilterState.EXCLUDED, filterStarted().get())
            assertEquals(FilterState.INCLUDED, filterBookmarked().get())
            assertEquals(Sort.DOWNLOADED, sortMode().get())
            assertEquals(DisplayMode.List, displayMode().get())
            assertEquals(chapterDefaults, chapterListDefaults().get())
            assertEquals(200, gridSize().get())
            assertFalse(sortAscending().get())
        }
        with(ui) {
            assertEquals(ThemeMode.Dark, themeMode().get())
            assertEquals(StartScreen.History, startScreen().get())
            assertEquals(33, lightTheme().get())
            assertEquals("de", language().get())
            assertFalse(colorPrimaryLight().isSet())
            assertFalse(colorSecondaryLight().isSet())
            assertEquals(PICKED_TERTIARY, colorTertiaryLight().get())
            assertFalse(colorPrimaryDark().isSet())
            assertFalse(colorTertiaryDark().isSet())
        }
        with(reader) {
            assertEquals(TappingInvertMode.BOTH, tappingInvertMode().get())
            assertEquals(ReaderBackground.System, background().get())
            assertEquals(ImageSaveTarget.Server, imageSaveTarget().get())
            assertEquals(listOf("RTL", "Long Strip", "My mode"), modes().get())
            assertEquals("My mode", mode().get())
            assertEquals(3, preload().get())
            assertEquals(Direction.Up, getMode("RTL").direction().get())
            assertEquals(ImageScale.SmartFit, getMode("RTL").imageScale().get())
            assertEquals(NavigationMode.EdgeNavigation, getMode("RTL").navigationMode().get())
            assertEquals(NavigationMode.Disabled, getMode("Long Strip").navigationMode().get())
            assertEquals(Direction.Left, getMode("My mode").direction().get())
            assertEquals(ImageScale.OriginalSize, getMode("My mode").imageScale().get())
            assertEquals(NavigationMode.KindlishNavigation, getMode("My mode").navigationMode().get())
            assertEquals(12, getMode("My mode").padding().get())
        }
        assertEquals(DiscordStatus.Dnd, discord.status().get())
        assertTrue(discord.enabled().get())
        with(server) {
            assertEquals(Proxy.SOCKS_PROXY, proxy().get())
            assertEquals(Auth.UI, auth().get())
            assertEquals("https://example.org", server().get())
            assertEquals(443, port().get())
            assertEquals("proxy.lan", proxySocksHost().get())
            assertEquals("sora", authUsername().get())
            assertEquals("basic-pass", authPassword().get())
        }
        with(user) {
            assertEquals("sora", simpleUsername().get())
            assertEquals("simple-pass", simplePassword().get())
            assertEquals("node0abc.node0", simpleSession().get())
            assertEquals("eyJhbGciOiJIUzI1NiJ9.access.sig", uiAccessToken().get())
            assertEquals("eyJhbGciOiJIUzI1NiJ9.refresh.sig", uiRefreshToken().get())
        }
        with(catalog) {
            assertEquals(DisplayMode.ComfortableGrid, displayMode().get())
            assertEquals(listOf(5L, 9_007_199_254_740_993L), migrationSources().get())
            assertEquals(setOf("en", "ja"), languages().get())
        }

        assertEquals(13, migration.version().get())
        assertFalse(migration.appVersion().isSet())
        assertEquals(emptyList(), migration.reverted().get())
    }

    @Test
    fun `values are stored by name and collections as JSON`() {
        seedV121()
        migrate()
        assertEquals("Updates", factory.settings("ui").getString("start_screen", ""))
        assertEquals("DOWNLOADED", factory.settings("library").getString("sort_mode", ""))
        assertEquals("Up", factory.settings("reader_RTL").getString("direction", ""))
        assertEquals("""["RTL","Long Strip","My mode"]""", factory.settings("reader").getString("modes", ""))
        assertEquals("[5,9007199254740993]", factory.settings("catalog").getString("migration_sources", ""))
        credentials.forEach { (at, plain) -> assertNotEquals(plain, factory.settings(at.first).getString(at.second, "")) }
        val options = factory.settings("library").getString("chapter_list_defaults", "")
        assertEquals(chapterDefaults, Json.decodeFromString(ChapterListOptions.serializer(), options))
        val flattened = listOf("library", "reader", "catalog").flatMap { store ->
            factory.settings(store).keys.filter { it.startsWith("chapter_list_defaults.") || it.startsWith("modes.") || it.startsWith("migration_sources.") }
        }
        assertEquals(emptyList(), flattened)
    }

    @Test
    fun `a value that can't be converted is reset and recorded`() {
        factory.settings("library").putInt("sort_mode", 42)
        factory.settings("reader").putInt("modes.size", 2)
        factory.settings("reader").putString("modes.0", "RTL")
        factory.settings("reader_RTL").putInt("direction", 9)
        factory.settings("library").putInt("chapter_list_defaults.sort", 7)
        factory.settings("library").putBoolean("chapter_list_defaults.descending", false)
        factory.settings("server").putInt("auth", 2)
        factory.settings("migration").putInt("version", 12)

        migrate()

        assertEquals(Sort.ALPHABETICAL, library.sortMode().get())
        assertFalse(library.sortMode().isSet())
        assertEquals(ChapterListOptions(descending = false), library.chapterListDefaults().get())
        assertFalse(reader.modes().isSet())
        assertFalse(factory.settings("reader_RTL").hasKey("direction"))
        assertFalse(factory.settings("server").hasKey("auth"))
        assertEquals(
            listOf(
                RevertedSetting(StoredSetting.LibrarySort),
                RevertedSetting(StoredSetting.ServerAuth),
                RevertedSetting(StoredSetting.ReaderModeDirection, "RTL"),
                RevertedSetting(StoredSetting.ReaderModes),
                RevertedSetting(StoredSetting.ChapterListDefaults),
            ),
            migration.reverted().get(),
        )
    }

    private fun snapshot() =
        listOf("library", "ui", "reader", "reader_RTL", "reader_My mode", "catalog", "server", "discord", "user")
            .associateWith { RuntimeEnvironment.getApplication().getSharedPreferences(it, 0).all.toMap() }

    @Test
    fun `steps are safe to run twice`() {
        seedV121()
        val scope = MigrationScope(factory::settings, cipher)
        PreferenceMigrations.steps.forEach { it.run(scope) }
        val once = snapshot()
        PreferenceMigrations.steps.forEach { it.run(scope) }
        val twice = snapshot()
        assertEquals(once, twice)
        assertEquals(emptyList(), scope.reverted())
    }

    @Test
    fun `a step reduced to reset deletes the old shape and records it`() {
        seed("library", "sort_mode", Sort.serializer(), Sort.UNREAD)
        seed("reader", "modes", ListSerializer(String.serializer()), listOf("RTL"))
        seed("reader_RTL", "direction", Direction.serializer(), Direction.Up)
        val scope = MigrationScope(factory::settings)
        PreferenceMigrations.steps.map { MigrationStep(it.version, converts = false, it.changes) }.forEach { it.run(scope) }
        assertFalse(library.sortMode().isSet())
        assertFalse(reader.modes().isSet())
        assertEquals(Direction.Left, reader.getMode("RTL").direction().get())
        assertEquals(
            listOf(
                RevertedSetting(StoredSetting.LibrarySort),
                RevertedSetting(StoredSetting.ReaderModeDirection, "RTL"),
                RevertedSetting(StoredSetting.ReaderModes),
            ),
            scope.reverted(),
        )
    }

    @Test
    fun `stored copies of a preset's colours go silently, and only those`() {
        val settings = factory.settings("ui")
        settings.putInt("theme_dark", 44)
        settings.putInt("color_primary_dark", 0xFFEDEDED.toInt())
        settings.putInt("color_secondary_dark", 0xFFAEC6FF.toInt())
        settings.putInt("theme_light", 100)
        settings.putInt("color_primary_light", 0xFF0057CE.toInt())
        val scope = MigrationScope(factory::settings, cipher)
        PreferenceMigrations.steps.forEach { it.run(scope) }
        assertFalse(ui.colorPrimaryDark().isSet())
        assertEquals(0xFFAEC6FF.toInt(), ui.colorSecondaryDark().get())
        assertEquals(0xFF0057CE.toInt(), ui.colorPrimaryLight().get())
        assertEquals(emptyList(), scope.reverted())
    }

    @Test
    fun `the reset form of the accent step records the theme colours`() {
        factory.settings("ui").putInt("theme_light", 31)
        factory.settings("ui").putInt("color_tertiary_light", 0xFFC0392B.toInt())
        val scope = MigrationScope(factory::settings)
        PreferenceMigrations.steps.map { MigrationStep(it.version, converts = false, it.changes) }.forEach { it.run(scope) }
        assertFalse(ui.colorTertiaryLight().isSet())
        assertEquals(listOf(RevertedSetting(StoredSetting.ThemeColors)), scope.reverted())
    }

    @Test
    fun `credentials the keystore can't encrypt are deleted and need a new sign-in`() {
        seedCredentials()
        factory.settings("migration").putInt("version", 12)
        RunMigrations(migration, factory).runMigrations(current = 13, cipher = AesGcmCipher { error("no keystore") })
        credentials.keys.forEach { (store, key) -> assertFalse(factory.settings(store).hasKey(key), key) }
        assertEquals(listOf(RevertedSetting(StoredSetting.ServerSignIn)), migration.reverted().get())
        assertTrue(migration.reverted().get().single().setting.needsLogin)
    }

    @Test
    fun `the reset form deletes plain credentials and keeps encrypted ones`() {
        seedCredentials()
        user.uiAccessToken().set("already encrypted")
        val scope = MigrationScope(factory::settings, cipher)
        V12.secrets.forEach { it.reset(scope) }
        assertEquals("already encrypted", user.uiAccessToken().get())
        assertFalse(factory.settings("user").hasKey("ui_refresh_token"))
        assertFalse(factory.settings("server").hasKey("auth_password"))
        assertEquals(listOf(RevertedSetting(StoredSetting.ServerSignIn)), scope.reverted())
    }

    @Test
    fun `runs from the larger of version and app_version, once`() {
        factory.settings("migration").putInt("app_version", 12)
        seed("library", "sort_mode", Sort.serializer(), Sort.UNREAD)
        assertEquals(12, migrate())
        assertEquals(Sort.UNREAD, library.sortMode().get())
        assertNull(migrate())

        factory.settings("migration").putInt("version", 13)
        factory.settings("library").putInt("sort_mode", 1)
        assertNull(migrate())
        assertEquals(1, factory.settings("library").getInt("sort_mode", -1))
    }

    @Test
    fun `a fresh install runs the steps on empty files`() {
        assertEquals(0, migrate())
        assertEquals(13, migration.version().get())
        assertEquals(emptyList(), migration.reverted().get())
        assertEquals(Sort.ALPHABETICAL, library.sortMode().get())
        assertFalse(library.sortMode().isSet())
    }

    @Test
    fun `reverted settings add up across updates`() {
        migration.reverted().set(listOf(RevertedSetting(StoredSetting.ThemeMode)))
        factory.settings("library").putInt("sort_mode", 42)
        factory.settings("migration").putInt("version", 12)
        migrate()
        assertEquals(
            listOf(RevertedSetting(StoredSetting.ThemeMode), RevertedSetting(StoredSetting.LibrarySort)),
            migration.reverted().get(),
        )
    }

    @Test
    fun `steps are ordered and none is newer than this build`() {
        val versions = PreferenceMigrations.steps.map { it.version }
        assertEquals(versions.sorted(), versions)
        assertTrue(versions.all { it <= BuildConfig.MIGRATION_CODE })
    }

    @Test
    fun `converters are dropped after the releases they are kept for`() {
        PreferenceMigrations.steps.filter { it.converts }.forEach {
            assertTrue(
                BuildConfig.MIGRATION_CODE - it.version <= PreferenceMigrations.KEEP_CONVERTERS_FOR,
                "the converter of step ${it.version} is older than ${PreferenceMigrations.KEEP_CONVERTERS_FOR} " +
                    "releases: set converts = false and list its settings in the release notes",
            )
        }
    }

    private companion object {
        val PICKED_TERTIARY = 0xFF123456.toInt()
    }
}
