/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android.data.download

import android.content.Context
import dev.bunko.android.R
import dev.bunko.android.data.notification.Notifications
import dev.bunko.android.data.service.ForegroundWhileActiveService
import dev.bunko.android.util.notificationBuilder
import dev.bunko.core.lang.chop
import dev.bunko.domain.download.model.DownloadQueueItem
import dev.bunko.domain.download.model.DownloadState
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.desc.desc
import dev.icerock.moko.resources.format
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlin.time.Duration.Companion.milliseconds
import dev.bunko.android.AppComponent

class AndroidDownloadService : ForegroundWhileActiveService() {
    override val notificationId = Notifications.ID_DOWNLOADER_DOWNLOADING

    private val downloads by lazy { AppComponent.getInstance(applicationContext).downloadService }

    override val isActive by lazy { downloads.isDownloading }

    override fun currentNotification() = progressNotification(downloads.downloadQueue.value.toProgress())

    @OptIn(FlowPreview::class)
    override suspend fun postProgress() {
        downloads.downloadQueue
            .map { it.toProgress() }
            .distinctUntilChanged()
            .sample(PROGRESS_INTERVAL)
            .collect { notify(progressNotification(it)) }
    }

    private val progressBuilder by lazy {
        notificationBuilder(Notifications.CHANNEL_DOWNLOADER_DOWNLOADING) {
            setSmallIcon(R.drawable.ic_round_get_app_24)
            setOnlyAlertOnce(true)
            setOngoing(true)
        }
    }

    private fun progressNotification(progress: DownloadProgress?) =
        with(progressBuilder) {
            if (progress == null) {
                setContentTitle(MR.strings.downloader_running.desc().toString(this@AndroidDownloadService))
                setContentText(null)
                setProgress(0, 0, true)
            } else {
                setContentTitle(progress.title)
                if (progress.max > 0) {
                    setContentText(
                        MR.strings.chapter_downloading_progress.format(progress.current, progress.max)
                            .toString(this@AndroidDownloadService),
                    )
                    setProgress(progress.max, progress.current, false)
                } else {
                    setContentText(null)
                    setProgress(0, 0, true)
                }
            }
            build()
        }

    companion object {
        private val PROGRESS_INTERVAL = 500.milliseconds

        fun start(context: Context) = ForegroundWhileActiveService.start(context, AndroidDownloadService::class.java)
    }
}

internal data class DownloadProgress(
    val title: String,
    val current: Int,
    val max: Int,
)

internal fun List<DownloadQueueItem>.toProgress(): DownloadProgress? {
    val item = lastOrNull { it.state == DownloadState.DOWNLOADING } ?: return null
    val max = item.chapter.pageCount.coerceAtLeast(0)
    val manga = item.manga.title
    val chapter = item.chapter.name.let { name ->
        if (name.startsWith(manga, ignoreCase = true)) name.drop(manga.length).trimStart(' ', '-') else name
    }
    return DownloadProgress(
        title = "${manga.chop(TITLE_MANGA_CHARS)} - $chapter".chop(TITLE_CHARS),
        current = (max * item.progress).toInt().coerceIn(0, max),
        max = max,
    )
}

private const val TITLE_MANGA_CHARS = 15
private const val TITLE_CHARS = 30
