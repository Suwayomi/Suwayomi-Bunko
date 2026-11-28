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
import dev.bunko.domain.download.service.DownloadService
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.desc.desc
import dev.icerock.moko.resources.format
import java.util.regex.Pattern

class AndroidDownloadService : ForegroundWhileActiveService() {
    override val notificationId = Notifications.ID_DOWNLOADER_DOWNLOADING

    override val isActive = DownloadService.isDownloading

    override fun currentNotification() = progressNotification(DownloadService.downloadQueue.value)

    override suspend fun postProgress() {
        DownloadService.downloadQueue.collect { notify(progressNotification(it)) }
    }

    private val progressBuilder by lazy {
        notificationBuilder(Notifications.CHANNEL_DOWNLOADER_DOWNLOADING) {
            setSmallIcon(R.drawable.ic_round_get_app_24)
            setOnlyAlertOnce(true)
            setOngoing(true)
        }
    }

    private fun progressNotification(queue: List<DownloadQueueItem>) =
        with(progressBuilder) {
            val item = queue.lastOrNull { it.state == DownloadState.DOWNLOADING }
            if (item == null) {
                setContentTitle(MR.strings.downloader_running.desc().toString(this@AndroidDownloadService))
                setContentText(null)
                setProgress(0, 0, true)
            } else {
                val max = item.chapter.pageCount
                val title = item.manga.title.chop(15)
                val chapter = item.chapter.name.replaceFirst(
                    "${Pattern.quote(title)}[\\s]*[-]*[\\s]*".toRegex(RegexOption.IGNORE_CASE),
                    "",
                )
                setContentTitle("$title - $chapter".chop(30))
                if (max > 0) {
                    val current = (max * item.progress).toInt().coerceIn(0, max)
                    setContentText(MR.strings.chapter_downloading_progress.format(current, max).toString(this@AndroidDownloadService))
                    setProgress(max, current, false)
                } else {
                    setContentText(null)
                    setProgress(0, 0, true)
                }
            }
            build()
        }

    companion object {
        fun start(context: Context) = ForegroundWhileActiveService.start(context, AndroidDownloadService::class.java)
    }
}
