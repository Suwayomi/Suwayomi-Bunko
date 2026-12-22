/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.remember
import cafe.adriel.voyager.navigator.Navigator
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.source.model.Source
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.sources.browse.components.SourceScreenContent
import dev.bunko.ui.sources.browse.components.rememberLibraryToggle
import dev.bunko.ui.sources.browse.filter.SourceFiltersViewModel
import dev.bunko.ui.sources.browse.filter.model.activeCount
import dev.bunko.ui.sources.browse.filter.model.toSourceFilter
import dev.bunko.ui.sources.settings.SourceSettingsScreen
import dev.bunko.ui.stateViewModel
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class SourceScreen(
    val source: Source,
    private val initialQuery: String? = null,
    private val startLatest: Boolean = false,
) : BaseScreen() {
    override val key: ScreenKey = source.id.toString()

    @Composable
    override fun Content() {
        val sourceVM = stateViewModel {
            sourceViewModel(it, SourceScreenViewModel.Params(source, initialQuery, startLatest))
        }
        val filterVM = stateViewModel {
            sourceFiltersViewModel(it, SourceFiltersViewModel.Params(source.id))
        }
        val activeFilters = rememberSaveable { mutableIntStateOf(0) }
        val filters by filterVM.filters.collectAsStateWithLifecycle()
        val navigator = LocalNavigator.currentOrThrow
        val onMangaLongClick = rememberLibraryToggle(
            categories = sourceVM.categories.collectAsStateWithLifecycle().value,
            findDuplicates = sourceVM::findDuplicates,
            onAdd = sourceVM::addToLibrary,
            onCreateCategory = sourceVM::createCategory,
            onRemove = sourceVM::removeFromLibrary,
        )
        val actions = remember(sourceVM, filterVM, navigator) { SourceScreenActions(sourceVM, filterVM, navigator, activeFilters) }
        SourceScreenContent(
            source = source,
            layout = sourceVM.layout.collectAsStateWithLifecycle().value,
            listing = sourceVM.listing.collectAsStateWithLifecycle().value,
            search = sourceVM.searchState.collectAsStateWithLifecycle().value,
            filters = SourceFilterState(
                filters = filters,
                activeCount = activeFilters.intValue,
                showing = filterVM.showingFilters.collectAsStateWithLifecycle().value,
                buttonShown = filterVM.filterButtonEnabled.collectAsStateWithLifecycle().value,
            ),
            actions = actions,
            onMangaLongClick = onMangaLongClick,
        )
    }
}

private class SourceScreenActions(
    private val sourceVM: SourceScreenViewModel,
    private val filterVM: SourceFiltersViewModel,
    private val navigator: Navigator,
    private val activeFilters: MutableIntState,
) : SourceActions {
    override fun openManga(mangaId: Long) = navigator.push(MangaScreen(mangaId))

    override fun back() {
        navigator.pop()
    }

    override fun openSettings(sourceId: Long) = navigator.push(SourceSettingsScreen(sourceId))

    override fun search(query: String) = sourceVM.search(query)

    override fun submitSearch() = sourceVM.submitSearch()

    override fun setMode(latest: Boolean) {
        if (activeFilters.intValue > 0) filterVM.resetFilters()
        activeFilters.intValue = 0
        sourceVM.setMode(latest)
    }

    override fun loadNextPage() = sourceVM.loadNextPage()

    override fun retry() {
        sourceVM.loadNextPage()
        if (!filterVM.loading.value && filterVM.filters.value.isEmpty()) filterVM.resetFilters()
    }

    override fun selectDisplayMode(displayMode: DisplayMode) = sourceVM.selectDisplayMode(displayMode)

    override fun setShowingFilters(showing: Boolean) = filterVM.showingFilters(showing)

    override fun applyFilters() {
        val applied = filterVM.filters.value.map { it.toSourceFilter() }
        activeFilters.intValue = applied.sumOf { it.activeCount() }
        sourceVM.updateFilters(applied)
        sourceVM.setUsingFilters(true)
        filterVM.showingFilters(false)
        sourceVM.submitSearch()
    }

    override fun resetFilters() {
        filterVM.resetFilters()
        sourceVM.updateFilters(emptyList())
        sourceVM.setUsingFilters(false)
        if (activeFilters.intValue > 0) sourceVM.submitSearch()
        activeFilters.intValue = 0
    }
}
