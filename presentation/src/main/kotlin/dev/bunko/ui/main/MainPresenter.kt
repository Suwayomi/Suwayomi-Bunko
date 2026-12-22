/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main

import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.domain.migration.service.MigrationPreferences
import dev.bunko.domain.server.ServerReachability
import dev.bunko.ui.reader.ReaderProgressSync
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.i18n.MR
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Presenter
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Inject

@Inject
class MainPresenter(
    uiPreferences: UiPreferences,
    libraryPreferences: LibraryPreferences,
    progressSync: ReaderProgressSync,
    serverReachability: ServerReachability,
    private val migrationPreferences: MigrationPreferences,
    contextWrapper: ContextWrapper,
) : Presenter(contextWrapper) {

    val startScreen = uiPreferences.startScreen().get()
    val syncStatus = progressSync.status
    val onDeviceOnly = libraryPreferences.onDeviceOnly().stateIn(scope)
    val incognito = uiPreferences.incognito().stateIn(scope)
    val dateFormat = uiPreferences.dateFormat().stateIn(scope)

    @OptIn(FlowPreview::class)
    val offline = serverReachability.offline
        .debounce { if (it) OFFLINE_SHOW_DELAY_MS else 0L }
        .stateIn(scope, SharingStarted.Eagerly, false)
    val confirmExit = uiPreferences.confirmExit().stateIn(scope)
    val revertedSettings = migrationPreferences.reverted().stateIn(scope)

    fun dismissRevertedSettings() {
        migrationPreferences.reverted().delete()
    }

    fun confirmExitToast() {
        toast(MR.strings.confirm_exit_toast.toPlatformString())
    }

    private companion object {
        private const val OFFLINE_SHOW_DELAY_MS = 1_500L
    }
}
