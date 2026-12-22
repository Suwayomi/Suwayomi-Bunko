/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.statistics

import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.toLoadState
import dev.bunko.domain.library.interactor.GetLibraryStatistics
import dev.bunko.domain.library.model.LibraryStatistics
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

@Inject
class StatisticsScreenViewModel(
    private val getLibraryStatistics: GetLibraryStatistics,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    private val _state = MutableStateFlow<LoadState<LibraryStatistics>>(LoadState.Loading)
    val state = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = LoadState.Loading
        scope.launch { _state.value = getLibraryStatistics.await().toLoadState() }
    }
}
