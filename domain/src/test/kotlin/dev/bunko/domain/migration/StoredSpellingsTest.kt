/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.migration

import dev.bunko.domain.chapter.model.ChapterDisplay
import dev.bunko.domain.chapter.model.ChapterSort
import dev.bunko.domain.discord.model.DiscordStatus
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.library.model.FilterState
import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.migration.model.StoredSetting
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageSaveTarget
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.domain.schedule.AniListStatus
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.ui.model.StartScreen
import dev.bunko.domain.ui.model.ThemeMode
import kotlinx.serialization.KSerializer
import org.junit.Test
import kotlin.test.assertTrue

class StoredSpellingsTest {
    private fun stored(
        serializer: KSerializer<*>,
        vararg names: String,
    ) {
        val live = (0 until serializer.descriptor.elementsCount).map(serializer.descriptor::getElementName)
        val missing = names.filter { it !in live }
        assertTrue(missing.isEmpty(), "${serializer.descriptor.serialName} no longer reads $missing")
    }

    @Test
    fun `preference enums keep their stored names`() {
        stored(FilterState.serializer(), *V12.FILTER_STATE.toTypedArray())
        stored(Sort.serializer(), *V12.LIBRARY_SORT.toTypedArray())
        stored(DisplayMode.serializer(), *V12.DISPLAY_MODE.toTypedArray())
        stored(ThemeMode.serializer(), *V12.THEME_MODE.toTypedArray())
        stored(StartScreen.serializer(), *V12.START_SCREEN.toTypedArray())
        stored(Direction.serializer(), *V12.DIRECTION.toTypedArray())
        stored(ImageScale.serializer(), *V12.IMAGE_SCALE.toTypedArray())
        stored(NavigationMode.serializer(), *V12.NAVIGATION_MODE.toTypedArray())
        stored(DiscordStatus.serializer(), *V12.DISCORD_STATUS.toTypedArray())
        stored(Proxy.serializer(), *V12.PROXY.toTypedArray())
        stored(Auth.serializer(), *V12.AUTH.filterNotNull().toTypedArray())
        stored(TappingInvertMode.serializer(), *V12.TAPPING_INVERT_MODE.toTypedArray())
        stored(ReaderBackground.serializer(), *V12.READER_BACKGROUND.toTypedArray())
        stored(ImageSaveTarget.serializer(), *V12.IMAGE_SAVE_TARGET.toTypedArray())
        stored(ChapterSort.serializer(), *V12.CHAPTER_SORT.toTypedArray())
        stored(ChapterDisplay.serializer(), *V12.CHAPTER_DISPLAY.toTypedArray())
    }

    @Test
    fun `reverted-settings entries keep their stored names`() {
        stored(
            StoredSetting.serializer(),
            "LibraryFilterDownloaded", "LibraryFilterUnread", "LibraryFilterCompleted", "LibraryFilterStarted",
            "LibraryFilterBookmarked", "LibrarySort", "LibraryDisplayMode", "ChapterListDefaults", "ThemeMode",
            "StartScreen", "ReaderModes", "ReaderModeDirection", "ReaderModeImageScale", "ReaderModeNavigation",
            "ReaderTapInvert", "ReaderBackground", "ReaderImageSaveTarget", "DiscordStatus", "ServerProxy",
            "ServerAuth", "SourcesDisplayMode", "MigrationSources",
        )
    }

    @Test
    fun `the AniList status file keeps its names`() {
        val live = AniListStatus.entries.map { it.name }
        listOf("Releasing", "Finished", "Hiatus", "Cancelled", "NotYetReleased").forEach {
            assertTrue(it in live, "AniListStatus no longer reads $it")
        }
    }
}
