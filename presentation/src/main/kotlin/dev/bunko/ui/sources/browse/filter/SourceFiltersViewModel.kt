/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.filter

import dev.bunko.ui.base.userMessage
import dev.bunko.domain.source.interactor.GetFilterList
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import androidx.lifecycle.SavedStateHandle
import dev.bunko.ui.base.state.getStateFlow
import dev.bunko.ui.sources.browse.filter.model.SourceFiltersView
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

class SourceFiltersViewModel(
    private val sourceId: Long,
    private val getFilterList: GetFilterList,
    contextWrapper: ContextWrapper,
    savedStateHandle: SavedStateHandle,
) : ViewModel(contextWrapper) {
    @Inject
    constructor(
        getFilterList: GetFilterList,
        contextWrapper: ContextWrapper,
        @Assisted savedStateHandle: SavedStateHandle,
        @Assisted params: Params,
    ) : this(
        params.sourceId,
        getFilterList,
        contextWrapper,
        savedStateHandle,
    )

    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()

    private val _filters = MutableStateFlow<ImmutableList<SourceFiltersView<*, *>>>(persistentListOf())
    val filters = _filters.asStateFlow()

    private val _showingFilters by savedStateHandle.getStateFlow { false }
    val showingFilters = _showingFilters.asStateFlow()

    val filterButtonEnabled = filters.map { it.isNotEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, false)

    init {
        getFilters()
    }

    fun showingFilters(show: Boolean) {
        _showingFilters.value = show
    }

    private fun getFilters() {
        getFilterList.asFlow(sourceId)
            .onEach {
                _filters.value = it.toView()
                _loading.value = false
            }
            .catch {
                toast(it.userMessage.toPlatformString())
                log.warn(it) { "Error getting filters" }
                _loading.value = false
            }
            .launchIn(scope)
    }

    fun resetFilters() {
        getFilters()
    }

    data class Params(
        val sourceId: Long,
    )

    private fun List<SourceFilter>.toView() =
        mapIndexed { index, sourceFilters ->
            SourceFiltersView(index, sourceFilters)
        }.toImmutableList()

    private companion object {
        private val log = logging()
    }
}
