/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.downloads

import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.userMessage
import dev.bunko.domain.base.ServerSubscriptions
import dev.bunko.domain.download.interactor.ClearDownloadQueue
import dev.bunko.domain.download.interactor.ReorderChapterDownload
import dev.bunko.domain.download.interactor.StartDownloading
import dev.bunko.domain.download.interactor.StopChapterDownload
import dev.bunko.domain.download.interactor.StopDownloading
import dev.bunko.domain.download.model.DownloadChapter
import dev.bunko.domain.download.service.DownloadService
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject

@Inject
class DownloadsScreenViewModel(
    private val serverSubscriptions: ServerSubscriptions,
    private val startDownloading: StartDownloading,
    private val stopDownloading: StopDownloading,
    private val clearDownloadQueue: ClearDownloadQueue,
    private val stopChapterDownload: StopChapterDownload,
    private val reorderChapterDownload: ReorderChapterDownload,
    downloadService: DownloadService,
    private val contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val serviceStatus = downloadService.status
    val serviceError = downloadService.subscriptionError
        .map { it?.userMessage?.toPlatformString() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    val downloaderStatus = downloadService.downloaderStatus
    val downloadQueue = downloadService.downloadQueue.map { it.toImmutableList() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    fun reconnect() = serverSubscriptions.restartDownloads()

    fun start() {
        scope.launch { startDownloading.await().onFailure { toastFailure(it) } }
    }

    fun pause() {
        scope.launch { stopDownloading.await().onFailure { toastFailure(it) } }
    }

    fun clear() {
        scope.launch { clearDownloadQueue.await().onFailure { toastFailure(it) } }
    }

    fun stopDownload(chapter: DownloadChapter) {
        scope.launch { stopChapterDownload.await(chapter.id).onFailure { toastFailure(it) } }
    }

    fun moveUp(chapter: DownloadChapter) {
        scope.launch {
            val index =
                downloadQueue.value.indexOfFirst { it.chapter.id == chapter.id }
            if (index == -1 || index <= 0) return@launch
            reorderChapterDownload.await(chapter.id, index - 1).onFailure { toastFailure(it) }
        }
    }

    fun moveDown(chapter: DownloadChapter) {
        scope.launch {
            val index =
                downloadQueue.value.indexOfFirst { it.chapter.id == chapter.id }
            if (index == -1 || index >= downloadQueue.value.lastIndex) return@launch
            reorderChapterDownload.await(chapter.id, index + 1).onFailure { toastFailure(it) }
        }
    }

    fun moveToTop(chapter: DownloadChapter) {
        scope.launch {
            reorderChapterDownload.await(chapter.id, 0).onFailure { toastFailure(it) }
        }
    }

    fun moveToBottom(chapter: DownloadChapter) {
        scope.launch {
            reorderChapterDownload.await(chapter.id, downloadQueue.value.lastIndex).onFailure { toastFailure(it) }
        }
    }

    fun restartDownloader() = serverSubscriptions.restartDownloads()
}
