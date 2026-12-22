/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse

import dev.bunko.domain.category.model.Category
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.base.toastFailure
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.domain.source.interactor.GetLatestManga
import dev.bunko.domain.source.interactor.GetMangaPage
import dev.bunko.domain.source.interactor.GetPopularManga
import dev.bunko.domain.source.interactor.GetSearchManga
import dev.bunko.domain.source.interactor.SourcePager
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.service.CatalogPreferences
import androidx.lifecycle.SavedStateHandle
import dev.bunko.ui.base.state.getStateFlow
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import dev.bunko.core.lang.stateFrom
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Inject
class SourceScreenViewModel(
    private val getLatestManga: GetLatestManga,
    private val getPopularManga: GetPopularManga,
    private val getSearchManga: GetSearchManga,
    private val catalogPreferences: CatalogPreferences,
    private val libraryPreferences: LibraryPreferences,
    private val getSourcePager: (CoroutineScope, GetMangaPage) -> SourcePager,
    private val libraryActions: SourceLibraryActions,
    contextWrapper: ContextWrapper,
    @Assisted private val savedStateHandle: SavedStateHandle,
    @Assisted params: Params,
) : ViewModel(contextWrapper) {
    private val source = params.source

    private val displayMode = catalogPreferences.displayMode().stateIn(scope)
    private val gridColumns = libraryPreferences.gridColumns().stateIn(scope)
    private val gridSize = libraryPreferences.gridSize().stateIn(scope)

    private val _isLatest by savedStateHandle.getStateFlow { params.startLatest }
    private val isLatest = _isLatest.asStateFlow()

    private val usingFilters by savedStateHandle.getStateFlow { false }
    private val filters = MutableStateFlow<List<SourceFilter>?>(null)

    private val _sourceSearchQuery by savedStateHandle.getStateFlow { params.initialQuery }
    private val sourceSearchQuery = _sourceSearchQuery.asStateFlow()

    private val query = MutableStateFlow(sourceSearchQuery.value)

    private val pager = MutableStateFlow(getPager())

    private val mangas = pager.flatMapLatest { it.mangas.map { mangas -> mangas.toImmutableList() } }
        .stateIn(scope, SharingStarted.Eagerly, persistentListOf())
    private val loading = pager.flatMapLatest { it.loading }
        .stateIn(scope, SharingStarted.Eagerly, true)
    private val hasNextPage = pager.flatMapLatest { it.hasNextPage }
        .stateIn(scope, SharingStarted.Eagerly, true)
    private val pageFailed = pager.flatMapLatest { it.pageFailed }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val isSearching = combine(query, usingFilters) { query, usingFilters -> query != null || usingFilters }
        .stateIn(scope, SharingStarted.Eagerly, false)

    val layout = scope.stateFrom(displayMode, gridColumns, gridSize) {
        SourceLayout(displayMode.value, gridColumns.value, gridSize.value)
    }

    val listing = scope.stateFrom(mangas, loading, hasNextPage, pageFailed) {
        SourceListing(mangas.value, loading.value, hasNextPage.value, pageFailed.value)
    }

    val searchState = scope.stateFrom(sourceSearchQuery, isSearching, isLatest) {
        SourceSearch(sourceSearchQuery.value, isSearching.value, isLatest.value)
    }

    init {
        pager.value.loadNextPage()
    }

    fun loadNextPage() {
        pager.value.loadNextPage()
    }

    /** Switching between popular and latest always leaves any search or filters behind. */
    fun setMode(toLatest: Boolean) {
        if (isLatest.value != toLatest || isSearching.value) {
            _isLatest.value = toLatest
            query.value = null
            _sourceSearchQuery.value = null
            usingFilters.value = false
            filters.value = null
            updatePager()
        }
    }

    private fun getPager(): SourcePager {
        val searchTerm = query.value
        val searchFilters = filters.value
        val fetcher = when {
            searchTerm != null || usingFilters.value -> GetMangaPage { page ->
                getSearchManga.await(sourceId = source.id, page = page, searchTerm = searchTerm, filters = searchFilters)
                    .onFailure { toastFailure(it) }
                    .getOrNull()
            }

            isLatest.value -> GetMangaPage { page -> getLatestManga.await(source, page).onFailure { toastFailure(it) }.getOrNull() }

            else -> GetMangaPage { page -> getPopularManga.await(source.id, page).onFailure { toastFailure(it) }.getOrNull() }
        }
        return getSourcePager(scope, fetcher)
    }

    private fun updatePager() {
        pager.value.cancel()
        pager.value = getPager()
        pager.value.loadNextPage()
    }

    fun startSearch(query: String?) {
        this.query.value = query
        updatePager()
    }

    fun setUsingFilters(usingFilters: Boolean) {
        this.usingFilters.value = usingFilters
    }

    fun search(query: String) {
        _sourceSearchQuery.value = query
    }

    fun updateFilters(filters: List<SourceFilter>) {
        this.filters.value = filters
    }

    fun submitSearch() {
        startSearch(sourceSearchQuery.value)
    }

    val categories = libraryActions.categories(scope) { toastFailure(it) }

    suspend fun findDuplicates(manga: Manga) = libraryActions.duplicates(manga)

    fun addToLibrary(
        manga: Manga,
        categories: List<Category>,
    ) {
        scope.launch { libraryActions.add(manga, categories) { toastFailure(it) } }
    }

    fun removeFromLibrary(manga: Manga) {
        scope.launch { libraryActions.remove(manga) { toastFailure(it) } }
    }

    suspend fun createCategory(name: String) = libraryActions.createCategory(name) { toastFailure(it) }

    fun selectDisplayMode(displayMode: DisplayMode) {
        catalogPreferences.displayMode().set(displayMode)
    }

    data class Params(
        val source: Source,
        val initialQuery: String?,
        val startLatest: Boolean = false,
    )

    override fun onDispose() {
        super.onDispose()
        pager.value.cancel()
    }
}
