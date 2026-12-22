/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui

import dev.bunko.ui.settings.tracking.SettingsTrackingViewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisallowComposableCalls
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.bunko.ui.base.LocalViewModels
import dev.bunko.ui.base.state.addScreenModelKey
import dev.bunko.ui.base.theme.AppThemePresenter
import dev.bunko.ui.categories.CategoriesScreenViewModel
import dev.bunko.ui.downloads.DownloadsScreenViewModel
import dev.bunko.ui.extensions.ExtensionsScreenViewModel
import dev.bunko.ui.library.LibraryScreenViewModel
import dev.bunko.ui.library.settings.LibrarySettingsViewModel
import dev.bunko.ui.main.MainPresenter
import dev.bunko.ui.main.about.AboutViewModel
import dev.bunko.ui.main.more.MoreViewModel
import dev.bunko.ui.main.components.DownloadsInfoPresenter
import dev.bunko.ui.main.components.LibraryUpdatesPresenter
import dev.bunko.ui.manga.MangaScreenViewModel
import dev.bunko.ui.offline.OfflineScreenViewModel
import dev.bunko.ui.reader.ReaderMenuViewModel
import dev.bunko.ui.settings.SettingsAdvancedViewModel
import dev.bunko.ui.settings.SettingsBackupViewModel
import dev.bunko.ui.settings.SettingsGeneralViewModel
import dev.bunko.ui.settings.SettingsLibraryViewModel
import dev.bunko.ui.settings.SettingsReaderViewModel
import dev.bunko.ui.settings.SettingsServerViewModel
import dev.bunko.ui.settings.SettingsSyncViewModel
import dev.bunko.ui.settings.ThemesViewModel
import dev.bunko.ui.sources.browse.SourceScreenViewModel
import dev.bunko.ui.sources.browse.filter.SourceFiltersViewModel
import dev.bunko.ui.sources.globalsearch.GlobalSearchViewModel
import dev.bunko.ui.sources.home.SourceHomeScreenViewModel
import dev.bunko.ui.sources.settings.SourceSettingsScreenViewModel
import dev.bunko.ui.statistics.StatisticsScreenViewModel
import dev.bunko.ui.migration.MigrationConfigViewModel
import dev.bunko.ui.migration.MigrationLibraryViewModel
import dev.bunko.ui.migration.MigrationListViewModel
import dev.bunko.ui.migration.MigrationViewModel
import dev.bunko.ui.history.ReadHistoryViewModel
import dev.bunko.ui.schedule.ScheduleViewModel
import dev.bunko.uicore.vm.Presenter
import dev.bunko.uicore.vm.ViewModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen

interface ViewModelComponent {
    val aboutViewModel: () -> AboutViewModel
    val appThemePresenter: () -> AppThemePresenter
    val categoryViewModel: () -> CategoriesScreenViewModel
    val downloadsViewModel: () -> DownloadsScreenViewModel
    val downloadsInfoPresenter: () -> DownloadsInfoPresenter
    val offlineViewModel: () -> OfflineScreenViewModel
    val statisticsViewModel: () -> StatisticsScreenViewModel
    val migrationLibraryViewModel: () -> MigrationLibraryViewModel
    val migrationViewModel: (params: MigrationViewModel.Params) -> MigrationViewModel
    val migrationConfigViewModel: () -> MigrationConfigViewModel
    val migrationListViewModel: (params: MigrationListViewModel.Params) -> MigrationListViewModel
    val extensionsViewModel: () -> ExtensionsScreenViewModel
    val libraryViewModel: (SavedStateHandle) -> LibraryScreenViewModel
    val librarySettingsViewModel: () -> LibrarySettingsViewModel
    val libraryUpdatesPresenter: () -> LibraryUpdatesPresenter
    val mainPresenter: () -> MainPresenter
    val moreViewModel: () -> MoreViewModel
    val mangaViewModel: (params: MangaScreenViewModel.Params) -> MangaScreenViewModel
    val readerViewModel: (params: ReaderMenuViewModel.Params) -> ReaderMenuViewModel
    val settingsAdvancedViewModel: () -> SettingsAdvancedViewModel
    val themesViewModel: () -> ThemesViewModel
    val settingsBackupViewModel: () -> SettingsBackupViewModel
    val settingsGeneralViewModel: () -> SettingsGeneralViewModel
    val settingsLibraryViewModel: () -> SettingsLibraryViewModel
    val settingsReaderViewModel: () -> SettingsReaderViewModel
    val settingsServerViewModel: () -> SettingsServerViewModel
    val settingsSyncViewModel: () -> SettingsSyncViewModel
    val settingsTrackingViewModel: () -> SettingsTrackingViewModel
    val sourceFiltersViewModel: (SavedStateHandle, params: SourceFiltersViewModel.Params) -> SourceFiltersViewModel
    val sourceSettingsViewModel: (params: SourceSettingsScreenViewModel.Params) -> SourceSettingsScreenViewModel
    val sourceHomeViewModel: (SavedStateHandle) -> SourceHomeScreenViewModel
    val globalSearchViewModel: (SavedStateHandle, params: GlobalSearchViewModel.Params) -> GlobalSearchViewModel
    val sourceViewModel: (SavedStateHandle, params: SourceScreenViewModel.Params) -> SourceScreenViewModel
    val readHistoryViewModel: () -> ReadHistoryViewModel
    val scheduleViewModel: () -> ScheduleViewModel
}

@Composable
inline fun <reified VM : ViewModel> Screen.viewModel(
    tag: String? = null,
    crossinline factory: @DisallowComposableCalls ViewModelComponent.() -> VM,
): VM {
    val viewModelFactory = LocalViewModels.current
    return rememberScreenModel(tag) { viewModelFactory.factory() }
}

@Composable
inline fun <P : Presenter> rememberPresenter(crossinline factory: @DisallowComposableCalls ViewModelComponent.() -> P): P {
    val viewModelFactory = LocalViewModels.current
    val presenter = remember { viewModelFactory.factory() }
    DisposableEffect(presenter) {
        onDispose(presenter::onDispose)
    }
    return presenter
}

@Composable
inline fun <reified VM : ViewModel> Screen.stateViewModel(
    tag: String? = null,
    crossinline factory: @DisallowComposableCalls ViewModelComponent.(SavedStateHandle) -> VM,
): VM {
    val viewModelFactory = LocalViewModels.current
    val owner = LocalLifecycleOwner.current as? HasDefaultViewModelProviderFactory
        ?: throw IllegalStateException("stateViewModel needs a screen's lifecycle owner, which Voyager provides")
    val handle = remember {
        owner.defaultViewModelCreationExtras
            .addScreenModelKey<VM>(this, tag)
            .createSavedStateHandle()
    }
    return rememberScreenModel(tag) { viewModelFactory.factory(handle) }
}
