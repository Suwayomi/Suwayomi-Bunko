/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ChromeReaderMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import dev.bunko.domain.ui.model.StartScreen
import dev.bunko.i18n.MR
import dev.bunko.presentation.R
import dev.bunko.ui.categories.CategoriesScreen
import dev.bunko.ui.downloads.DownloadsScreen
import dev.bunko.ui.extensions.ExtensionsScreen
import dev.bunko.ui.history.HistoryScreen
import dev.bunko.ui.library.LibraryScreen
import dev.bunko.ui.main.about.AboutScreen
import dev.bunko.ui.main.components.DownloadsExtraInfo
import dev.bunko.ui.main.more.MoreScreen
import dev.bunko.ui.offline.OfflineScreen
import dev.bunko.ui.schedule.ScheduleScreen
import dev.bunko.ui.settings.SettingsAdvancedScreen
import dev.bunko.ui.settings.SettingsAppearanceScreen
import dev.bunko.ui.settings.SettingsBackupScreen
import dev.bunko.ui.settings.SettingsGeneralScreen
import dev.bunko.ui.settings.SettingsLibraryScreen
import dev.bunko.ui.settings.SettingsReaderScreen
import dev.bunko.ui.settings.SettingsSyncScreen
import dev.bunko.ui.settings.SettingsTrackingScreen
import dev.bunko.ui.sources.SourcesScreen
import dev.bunko.ui.statistics.StatisticsScreen
import dev.icerock.moko.resources.StringResource
import kotlin.reflect.KClass

class Route(
    val screen: KClass<out Screen>,
    val create: () -> Screen,
)

private inline fun <reified S : Screen> route(noinline create: () -> S) = Route(S::class, create)

enum class TopLevelMenus(
    val textKey: StringResource,
    @param:DrawableRes val icon: Int,
    val route: Route,
    private val alsoSelectedOn: List<KClass<out Screen>> = emptyList(),
) {
    Library(MR.strings.location_library, R.drawable.anim_nav_library, route { LibraryScreen() }),
    History(MR.strings.location_history, R.drawable.anim_nav_history, route { HistoryScreen() }),
    Schedule(MR.strings.location_schedule, R.drawable.anim_nav_schedule, route { ScheduleScreen() }),
    Browse(
        MR.strings.location_browse,
        R.drawable.anim_nav_browse,
        route { SourcesScreen() },
        alsoSelectedOn = listOf(ExtensionsScreen::class),
    ),
    More(MR.strings.location_more, R.drawable.anim_nav_more, route { MoreScreen() }),
    ;

    fun isSelected(navigator: Navigator): Boolean {
        val current = navigator.items.first()::class
        return current == route.screen || current in alsoSelectedOn
    }
}

private val EXTENSIONS = route { ExtensionsScreen() }

val StartScreen.route: Route
    get() = when (this) {
        StartScreen.Library -> TopLevelMenus.Library.route
        StartScreen.History -> TopLevelMenus.History.route
        StartScreen.Schedule -> TopLevelMenus.Schedule.route
        StartScreen.Sources -> TopLevelMenus.Browse.route
        StartScreen.Extensions -> EXTENSIONS
    }

enum class MoreMenus(
    val textKey: StringResource,
    val descriptionKey: StringResource,
    val icon: ImageVector,
    val group: Group,
    val route: Route,
    val extraInfo: (@Composable () -> Unit)? = null,
) {
    Downloads(
        MR.strings.location_downloads,
        MR.strings.location_downloads_desc,
        Icons.Outlined.Download,
        Group.Places,
        route { DownloadsScreen() },
        extraInfo = { DownloadsExtraInfo() },
    ),
    Offline(MR.strings.more_offline_chapters, MR.strings.location_offline_desc, Icons.Outlined.PhoneAndroid, Group.Places, route { OfflineScreen() }),
    Statistics(MR.strings.location_statistics, MR.strings.location_statistics_desc, Icons.Outlined.QueryStats, Group.Places, route { StatisticsScreen() }),
    General(MR.strings.settings_general, MR.strings.settings_general_desc, Icons.Rounded.Tune, Group.Settings, route { SettingsGeneralScreen() }),
    Appearance(MR.strings.settings_appearance, MR.strings.settings_appearance_desc, Icons.Rounded.Palette, Group.Settings, route { SettingsAppearanceScreen() }),
    Reader(
        MR.strings.settings_reader,
        MR.strings.settings_reader_desc,
        Icons.AutoMirrored.Rounded.ChromeReaderMode,
        Group.Settings,
        route { SettingsReaderScreen() },
    ),
    LibrarySettings(
        MR.strings.settings_library,
        MR.strings.settings_library_desc,
        Icons.Rounded.CollectionsBookmark,
        Group.Settings,
        route { SettingsLibraryScreen() },
    ),
    Tracking(MR.strings.settings_tracking_discord, MR.strings.settings_tracking_desc, Icons.Rounded.Sync, Group.Settings, route { SettingsTrackingScreen() }),
    Categories(MR.strings.location_categories, MR.strings.more_categories_desc, Icons.Rounded.Category, Group.Settings, route { CategoriesScreen() }),
    Backup(MR.strings.settings_backup_restore, MR.strings.settings_backup_desc, Icons.Rounded.Backup, Group.Settings, route { SettingsBackupScreen() }),
    Sync(MR.strings.settings_sync, MR.strings.settings_sync_desc, Icons.Rounded.CloudSync, Group.Settings, route { SettingsSyncScreen() }),
    Advanced(MR.strings.settings_advanced, MR.strings.settings_advanced_desc, Icons.Rounded.Code, Group.Settings, route { SettingsAdvancedScreen() }),
    About(MR.strings.location_about, MR.strings.location_about_desc, Icons.Outlined.Info, Group.About, route { AboutScreen() }),
    ;

    enum class Group { Places, Settings, About }

    companion object {
        val groups: List<List<MoreMenus>> = Group.entries.map { group -> entries.filter { it.group == group } }
    }
}
