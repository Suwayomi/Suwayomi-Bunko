/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.settings

import dev.bunko.domain.source.interactor.GetSourceSettings
import dev.bunko.domain.source.interactor.SetSourceSetting
import dev.bunko.domain.source.model.sourcepreference.SourcePreference
import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.sources.settings.model.SourceSettingsView
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject

@Inject
class SourceSettingsScreenViewModel(
    private val getSourceSettings: GetSourceSettings,
    private val setSourceSetting: SetSourceSetting,
    contextWrapper: ContextWrapper,
    @Assisted private val params: Params,
) : ViewModel(contextWrapper) {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()

    private val _sourceSettings = MutableStateFlow<ImmutableList<SourceSettingsView<*, *>>>(persistentListOf())
    val sourceSettings = _sourceSettings.asStateFlow()

    init {
        getSourceSettings()
        sourceSettings.mapLatest { settings ->
            supervisorScope {
                settings.forEach { setting ->
                    setting.state.drop(1)
                        .filterNotNull()
                        .onEach {
                            setSourceSetting.await(params.sourceId, setting.changedProps()).onFailure { toastFailure(it) }
                            getSourceSettings()
                        }
                        .launchIn(this)
                }
            }
        }.launchIn(scope)
    }

    private fun getSourceSettings() {
        scope.launch {
            getSourceSettings.await(params.sourceId)
                .onSuccess { _sourceSettings.value = it.toView() }
                .onFailure { toastFailure(it) }
            _loading.value = false
        }
    }

    data class Params(
        val sourceId: Long,
    )

    private fun List<SourcePreference>.toView() =
        mapIndexed { index, sourcePreference ->
            SourceSettingsView(index, sourcePreference)
        }.toImmutableList()

    private companion object {
        private val log = logging()
    }
}
