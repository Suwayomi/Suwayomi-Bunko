/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.about

import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.loaded
import dev.bunko.ui.base.toLoadState
import dev.bunko.core.util.DateHandler
import dev.bunko.domain.settings.interactor.AboutServer
import dev.bunko.domain.settings.model.About
import dev.bunko.domain.updates.interactor.UpdateChecker
import dev.bunko.domain.updates.interactor.UpdateChecker.Update
import dev.bunko.i18n.MR
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import kotlin.time.Instant

@Inject
class AboutViewModel(
    private val dateHandler: DateHandler,
    private val aboutServer: AboutServer,
    private val updateChecker: UpdateChecker,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    private val _serverAbout = MutableStateFlow<LoadState<About>>(LoadState.Loading)
    val serverAbout = _serverAbout.asStateFlow()

    val formattedBuildTime = serverAbout.map { state ->
        val about = state.loaded ?: return@map ""
        getFormattedDate(Instant.fromEpochSeconds(about.buildTime))
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    private val _updates = Channel<Update.UpdateFound>(Channel.BUFFERED)
    val updates = _updates.receiveAsFlow()

    init {
        getAbout()
    }

    fun retryAbout() {
        if (_serverAbout.value is LoadState.Failed) getAbout()
    }

    private fun getAbout() {
        scope.launch {
            _serverAbout.value = LoadState.Loading
            _serverAbout.value = aboutServer.await().toLoadState()
        }
    }

    fun checkForUpdates() {
        scope.launch {
            toast(MR.strings.update_check_look_for_updates.toPlatformString())
            when (val update = updateChecker.await(true).onFailure { toastFailure(it) }.getOrNull()) {
                is Update.UpdateFound -> _updates.send(update)
                is Update.NoUpdatesFound -> toast(MR.strings.update_check_no_new_updates.toPlatformString())
                null -> Unit
            }
        }
    }

    private fun getFormattedDate(time: Instant): String = dateHandler.dateTimeFormat(time)
}
