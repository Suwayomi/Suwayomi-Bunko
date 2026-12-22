/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.globalsearch

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.ui.sources.browse.SourceLibraryActions
import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.userMessage
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.interactor.GetSearchManga
import dev.bunko.domain.source.interactor.GetSourceList
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.service.CatalogPreferences
import dev.icerock.moko.resources.StringResource
import androidx.lifecycle.SavedStateHandle
import dev.bunko.ui.base.state.getStateFlow
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Inject
class GlobalSearchViewModel(
    private val getSourceList: GetSourceList,
    private val getSearchManga: GetSearchManga,
    private val getManga: GetManga,
    private val libraryActions: SourceLibraryActions,
    serverListeners: ServerListeners,
    catalogPreferences: CatalogPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val savedStateHandle: SavedStateHandle,
    @Assisted params: Params,
) : ViewModel(contextWrapper) {
    private val _query by savedStateHandle.getStateFlow { params.initialQuery }
    val query = _query.asStateFlow()

    private val installedSources = MutableStateFlow(emptyList<Source>())

    private val languages = catalogPreferences.languages().stateIn(scope)

    private val pinned = catalogPreferences.pinnedSources().stateIn(scope)

    private val _pinnedOnly = catalogPreferences.globalSearchPinnedOnly().asStateFlow()
    val pinnedOnly = _pinnedOnly.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    val sources = combine(installedSources, languages, pinned, _pinnedOnly) { installedSources, languages, pinned, pinnedOnly ->
        installedSources.filter {
            (it.lang in languages || it.id == Source.LOCAL_SOURCE_ID) &&
                (!pinnedOnly || it.id.toString() in pinned)
        }.toImmutableList()
    }.stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    private val search by savedStateHandle.getStateFlow { params.initialQuery }

    private val _results = MutableStateFlow<PersistentMap<Long, Search>>(persistentMapOf())
    val results = _results.asStateFlow()

    val categories = libraryActions.categories(scope) { toastFailure(it) }

    init {
        getSources()
        readySearch()
        serverListeners.mangaListener
            .onEach { refreshShown(it.toSet()) }
            .launchIn(scope)
    }

    // results are a snapshot of each source, so titles changed elsewhere are fetched again to keep badges right
    private suspend fun refreshShown(changed: Set<Long>) {
        val fresh = _results.value.values.asSequence()
            .filterIsInstance<Search.Success>()
            .flatMap { it.mangaList }
            .filter { it.id in changed }
            .distinctBy { it.id }
            .toList()
            .mapNotNull { getManga.await(it.id).getOrNull() }
            .associateBy { it.id }
        if (fresh.isEmpty()) return
        _results.update { results ->
            results.mutate { map ->
                results.forEach { (sourceId, search) ->
                    if (search is Search.Success && search.mangaList.any { it.id in fresh }) {
                        map[sourceId] = search.copy(mangaList = search.mangaList.map { fresh[it.id] ?: it }.toImmutableList())
                    }
                }
            }
        }
    }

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

    private fun getSources() {
        scope.launch {
            getSourceList.await()
                .onSuccess { sources ->
                    installedSources.value = sources.sortedWith(
                        compareBy<Source, String>(String.CASE_INSENSITIVE_ORDER) { it.lang }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                    )
                }
                .onFailure { toastFailure(it) }
            _isLoading.value = false
        }
    }

    private val semaphore = Semaphore(5)

    private var searchedQuery: String? = null

    private fun readySearch() {
        search
            .combine(sources) { query, sources ->
                query to sources
            }
            .mapLatest { (query, sources) ->
                if (query != searchedQuery) {
                    _results.value = persistentMapOf()
                    searchedQuery = query
                }
                val done = _results.value
                supervisorScope {
                    sources.filter { it.id !in done }.map { source ->
                        async {
                            semaphore.withPermit {
                                val result = getSearchManga.await(source, 1, query, null).fold(
                                    onSuccess = { if (it.mangaList.isEmpty()) Search.Empty else Search.Success(it.mangaList.toImmutableList()) },
                                    onFailure = { Search.Failure(it.userMessage) },
                                )
                                _results.update { it.put(source.id, result) }
                            }
                        }
                    }.awaitAll()
                }
            }
            .catch {
                log.warn(it) { "Error running global search" }
            }
            .flowOn(Dispatchers.IO)
            .launchIn(scope)
    }

    fun setQuery(query: String) {
        _query.value = query
    }

    fun startSearch(query: String) {
        search.value = query
    }

    fun setPinnedOnly(pinnedOnly: Boolean) {
        _pinnedOnly.value = pinnedOnly
    }

    data class Params(
        val initialQuery: String,
    )

    sealed class Search {
        data object Searching : Search()

        data object Empty : Search()

        data class Success(
            val mangaList: ImmutableList<Manga>,
        ) : Search()

        data class Failure(
            val message: StringResource,
        ) : Search()
    }

    private companion object {
        private val log = logging()
    }
}
