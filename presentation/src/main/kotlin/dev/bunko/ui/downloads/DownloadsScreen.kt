/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.downloads

import dev.bunko.ui.base.screen.BaseScreen
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.ui.downloads.components.DownloadsScreenContent
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class DownloadsScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { downloadsViewModel() }
        val navigator = LocalNavigator.currentOrThrow
        DownloadsScreenContent(
            downloadQueue = vm.downloadQueue.collectAsStateWithLifecycle().value,
            downloadStatus = vm.downloaderStatus.collectAsStateWithLifecycle().value,
            serviceStatus = vm.serviceStatus.collectAsStateWithLifecycle().value,
            serviceError = vm.serviceError.collectAsStateWithLifecycle().value,
            reconnect = vm::reconnect,
            startDownloading = vm::start,
            pauseDownloading = vm::pause,
            clearQueue = vm::clear,
            onMangaClick = { navigator push MangaScreen(it) },
            stopDownload = vm::stopDownload,
            moveDownloadUp = vm::moveUp,
            moveDownloadDown = vm::moveDown,
            moveDownloadToTop = vm::moveToTop,
            moveDownloadToBottom = vm::moveToBottom,
        )
    }
}
