/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.components

import dev.bunko.domain.base.ServerSubscriptions
import dev.bunko.domain.library.service.LibraryUpdateService
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Presenter
import me.tatarka.inject.annotations.Inject

@Inject
class LibraryUpdatesPresenter(
    private val serverSubscriptions: ServerSubscriptions,
    libraryUpdateService: LibraryUpdateService,
    contextWrapper: ContextWrapper,
) : Presenter(contextWrapper) {
    val serviceStatus = libraryUpdateService.status
    val jobsInfo = libraryUpdateService.jobsInfo

    fun restartLibraryUpdates() = serverSubscriptions.restartLibraryUpdates()
}
