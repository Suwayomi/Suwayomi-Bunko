/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.home

import androidx.compose.runtime.Stable
import dev.bunko.ui.base.LanguageGroup
import dev.bunko.ui.base.groupedByLanguage
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.source.interactor.GetSourceList
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.i18n.MR
import androidx.lifecycle.SavedStateHandle
import dev.bunko.ui.base.state.getStateFlow
import dev.bunko.ui.base.toastFailure
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Inject
class SourceHomeScreenViewModel(
    private val getSourceList: GetSourceList,
    private val serverListeners: ServerListeners,
    catalogPreferences: CatalogPreferences,
    contextWrapper: ContextWrapper,
    @Assisted private val savedStateHandle: SavedStateHandle,
) : ViewModel(contextWrapper) {
    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    private val installedSources = MutableStateFlow(emptyList<Source>())

    private val _languages = catalogPreferences.languages().asStateFlow()
    val languages = _languages.asStateFlow()
        .map { it.toImmutableSet() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentSetOf())

    private val _pinned = catalogPreferences.pinnedSources().asStateFlow()

    val sources = combine(installedSources, languages, _pinned) { installedSources, languages, pinnedIds ->
        val visible = installedSources
            .distinctBy { it.id }
            .filter {
                it.lang in languages || it.id == Source.LOCAL_SOURCE_ID
            }
        val (pinned, unpinned) = visible.partition { it.id.toString() in pinnedIds }
        val byName = compareBy<Source, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val pinnedItems = if (pinned.isEmpty()) {
            emptyList()
        } else {
            listOf(SourceUI.PinnedHeader) + pinned.sortedWith(byName).map { SourceUI.SourceItem(it, isPinned = true) }
        }
        val grouped = unpinned
            .sortedWith(byName)
            .groupedByLanguage { it.displayLang }
            .flatMap { (group, sources) -> listOf(SourceUI.Header(group)) + sources.map { SourceUI.SourceItem(it) } }
        (pinnedItems + grouped).toImmutableList()
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val sourceLanguages = installedSources.map { sources ->
        sources.map { it.lang }.distinct().minus(Source.LOCAL_SOURCE_LANG)
            .toImmutableList()
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    private val _query by savedStateHandle.getStateFlow { "" }
    val query = _query.asStateFlow()

    init {
        getSources()
    }

    private fun getSources() {
        serverListeners.combineSources(flow { emit(getSourceList.await()) })
            .onEach { sources ->
                sources.onSuccess { installedSources.value = it }.onFailure { toastFailure(it) }
                _isLoading.value = false
            }
            .launchIn(scope)
    }

    fun setEnabledLanguages(langs: Set<String>) {
        _languages.value = langs
    }

    fun togglePinned(source: Source) {
        val id = source.id.toString()
        _pinned.value = if (id in _pinned.value) _pinned.value - id else _pinned.value + id
    }

    fun setQuery(query: String) {
        _query.value = query
    }
}

@Stable
sealed class SourceUI {
    data object PinnedHeader : SourceUI()

    @Stable
    data class Header(
        val language: LanguageGroup,
    ) : SourceUI()

    @Stable
    data class SourceItem(
        val source: Source,
        val isPinned: Boolean = false,
    ) : SourceUI()
}
