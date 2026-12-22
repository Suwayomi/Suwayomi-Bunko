/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.components

import dev.bunko.domain.base.ServerSubscriptions
import dev.bunko.domain.download.service.DownloadService
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Presenter
import me.tatarka.inject.annotations.Inject

@Inject
class DownloadsInfoPresenter(
    private val serverSubscriptions: ServerSubscriptions,
    downloadService: DownloadService,
    contextWrapper: ContextWrapper,
) : Presenter(contextWrapper) {
    val serviceStatus = downloadService.status
    val downloaderStatus = downloadService.downloaderStatus
    val downloadQueue = downloadService.downloadQueue

    fun restartDownloader() = serverSubscriptions.restartDownloads()
}
