/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.service

import dev.bunko.domain.base.ServerSubscription
import dev.bunko.domain.base.ServiceStatus
import dev.bunko.domain.download.model.DownloadQueueItem
import dev.bunko.domain.download.model.DownloadState
import dev.bunko.domain.download.model.DownloadUpdateType
import dev.bunko.domain.download.model.DownloaderState
import com.diamondedge.logging.logging
import dev.bunko.core.di.AppScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.tatarka.inject.annotations.Inject

@AppScope
@Inject
class DownloadService(
    private val downloadRepository: DownloadRepository,
) : ServerSubscription {
    private val _status = MutableStateFlow(ServiceStatus.STARTING)
    val status: StateFlow<ServiceStatus> = _status.asStateFlow()

    private val _subscriptionError = MutableStateFlow<Throwable?>(null)
    val subscriptionError: StateFlow<Throwable?> = _subscriptionError.asStateFlow()

    private val _downloadQueue = MutableStateFlow(emptyList<DownloadQueueItem>())
    val downloadQueue: StateFlow<List<DownloadQueueItem>> = _downloadQueue.asStateFlow()

    private val _downloaderStatus = MutableStateFlow(DownloaderState.STOPPED)
    val downloaderStatus: StateFlow<DownloaderState> = _downloaderStatus.asStateFlow()

    val isDownloading: Flow<Boolean> = combine(_downloaderStatus, _downloadQueue) { downloader, queue ->
        downloader == DownloaderState.STARTED &&
            queue.any { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
    }.distinctUntilChanged()

    fun registerWatch(mangaId: Long): Flow<List<DownloadQueueItem>> = _downloadQueue.map { queue -> queue.filter { it.manga.id == mangaId } }

    override val name = "Download subscription"

    override fun connecting(
        stalled: Boolean,
        failure: Throwable?,
    ) {
        if (failure != null) _subscriptionError.value = failure
        _status.value = if (stalled) ServiceStatus.STOPPED else ServiceStatus.STARTING
    }

    override fun subscription(): Flow<Unit> {
        return downloadRepository.downloadSubscription()
            .map { updates ->
                _status.value = ServiceStatus.RUNNING
                _subscriptionError.value = null
                if (updates.omittedUpdates) {
                    log.info { "Omitted updates detected, fetching fresh download status" }
                    fetchDownloadStatus()
                    return@map
                }
                if (updates.initial != null) {
                    _downloadQueue.value = updates.initial
                }
                _downloaderStatus.value = updates.state
                updates.updates?.forEach { update ->
                    when (update.type) {
                        DownloadUpdateType.QUEUED -> {
                            update.download?.let { download ->
                                _downloadQueue.update {
                                    it.filter { it.chapter.id != download.chapter.id }.toMutableList().apply {
                                        add(download.position.coerceIn(0, size), download)
                                    }
                                }
                            }
                        }
                        DownloadUpdateType.DEQUEUED -> {
                            _downloadQueue.update {
                                it.filter { it.chapter.id != update.download?.chapter?.id }
                            }
                        }
                        DownloadUpdateType.PAUSED -> {
                            _downloaderStatus.value = DownloaderState.STOPPED
                        }
                        DownloadUpdateType.STOPPED -> {
                            _downloaderStatus.value = DownloaderState.STOPPED
                        }
                        DownloadUpdateType.ERROR -> {
                            update.download?.let { download ->
                                _downloadQueue.update {
                                    it.map { chapter ->
                                        if (chapter.chapter.id == download.chapter.id) {
                                            chapter.copy(state = download.state)
                                        } else {
                                            chapter
                                        }
                                    }
                                }
                            }
                        }
                        DownloadUpdateType.PROGRESS -> {
                            update.download?.let { download ->
                                _downloadQueue.update {
                                    it.map { chapter ->
                                        if (chapter.chapter.id == download.chapter.id) {
                                            chapter.copy(progress = download.progress, state = download.state, chapter = download.chapter)
                                        } else {
                                            chapter
                                        }
                                    }
                                }
                            }
                        }
                        DownloadUpdateType.FINISHED -> {
                            _downloadQueue.update {
                                it.filter { it.chapter.id != update.download?.chapter?.id }
                            }
                        }
                        DownloadUpdateType.POSITION -> {
                            update.download?.let { download ->
                                _downloadQueue.update {
                                    val index = it.indexOfFirst { it.chapter.id == download.chapter.id }
                                    if (index != -1) {
                                        it.toMutableList().apply {
                                            removeAt(index)
                                            add(download.position.coerceIn(0, size), download)
                                        }.toList()
                                    } else it
                                }

                            }
                        }
                        null -> {
                        }
                    }
                }
            }
    }

    private suspend fun fetchDownloadStatus() {
        val status = downloadRepository.downloadStatus()
        _downloadQueue.value = status.queue
        _downloaderStatus.value = status.status
    }

    companion object {
        private val log = logging()
    }
}
