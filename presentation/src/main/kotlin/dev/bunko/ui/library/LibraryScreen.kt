/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.bunko.domain.base.ServiceStatus
import dev.bunko.ui.library.settings.LibrarySheet
import dev.bunko.ui.main.components.LibraryUpdatesPresenter
import dev.bunko.ui.reader.ReaderLauncher
import cafe.adriel.voyager.navigator.Navigator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.library.components.LibraryScreenContent
import dev.bunko.ui.library.settings.getLibraryDisplay
import dev.bunko.ui.library.settings.getLibraryFilters
import dev.bunko.ui.library.settings.getLibrarySort
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.migration.MigrationConfigScreen
import dev.bunko.ui.reader.rememberReaderLauncher
import dev.bunko.ui.sources.globalsearch.GlobalSearchScreen
import dev.bunko.ui.stateViewModel
import dev.bunko.ui.rememberPresenter
import dev.bunko.ui.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class LibraryScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = stateViewModel { libraryViewModel(it) }
        val settingsVM = viewModel { librarySettingsViewModel() }
        val updates = rememberPresenter { libraryUpdatesPresenter() }
        val navigator = LocalNavigator.currentOrThrow
        val readerLauncher = rememberReaderLauncher()
        val actions = remember(vm, updates, navigator, readerLauncher) { LibraryScreenActions(vm, updates, navigator, readerLauncher) }
        val sheet: @Composable () -> Unit = remember(settingsVM) {
            {
                LibrarySheet(
                    libraryFilters = getLibraryFilters(settingsVM),
                    librarySort = getLibrarySort(settingsVM),
                    libraryDisplay = getLibraryDisplay(settingsVM),
                )
            }
        }
        LibraryScreenContent(
            libraryState = vm.categories.collectAsStateWithLifecycle().value,
            selectedCategoryIndex = vm.selectedCategoryIndex.collectAsStateWithLifecycle().value,
            layout = vm.layout.collectAsStateWithLifecycle().value,
            controls = vm.controls.collectAsStateWithLifecycle().value,
            resume = vm.resume.collectAsStateWithLifecycle().value,
            editableCategories = vm.editableCategories.collectAsStateWithLifecycle().value,
            updatesStopped = updates.serviceStatus.collectAsStateWithLifecycle().value == ServiceStatus.STOPPED,
            updating = updates.jobsInfo.collectAsStateWithLifecycle().value.isRunning,
            getLibraryForPage = { vm.getLibraryForCategoryId(it).collectAsStateWithLifecycle() },
            sheet = sheet,
            actions = actions,
        )
    }
}

private class LibraryScreenActions(
    private val vm: LibraryScreenViewModel,
    private val updates: LibraryUpdatesPresenter,
    private val navigator: Navigator,
    private val readerLauncher: ReaderLauncher,
) : LibraryActions,
    LibraryModelActions by vm {
    override fun openManga(mangaId: Long) = navigator.push(MangaScreen(mangaId))

    override fun resume(
        chapterId: Long,
        mangaId: Long,
    ) = readerLauncher.launch(chapterId, mangaId)

    override fun globalSearch(query: String) = navigator.push(GlobalSearchScreen(query))

    override fun migrate(mangaIds: Set<Long>) = navigator.push(MigrationConfigScreen(mangaIds.toList()))

    override fun restartLibraryUpdates() = updates.restartLibraryUpdates()
}
