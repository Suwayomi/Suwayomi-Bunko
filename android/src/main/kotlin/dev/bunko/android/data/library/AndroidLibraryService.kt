/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android.data.library

import android.content.Context
import dev.bunko.android.R
import dev.bunko.android.data.notification.Notifications
import dev.bunko.android.data.service.ForegroundWhileActiveService
import dev.bunko.android.util.notificationBuilder
import dev.bunko.domain.library.model.UpdaterJobsInfo
import dev.bunko.domain.library.service.LibraryUpdateService
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.format

class AndroidLibraryService : ForegroundWhileActiveService() {
    override val notificationId = Notifications.ID_LIBRARY_PROGRESS

    override val isActive = LibraryUpdateService.isUpdating

    override fun currentNotification() = progressNotification(LibraryUpdateService.jobsInfo.value)

    override suspend fun postProgress() {
        LibraryUpdateService.jobsInfo.collect { if (it.isRunning) notify(progressNotification(it)) }
    }

    private val progressBuilder by lazy {
        notificationBuilder(Notifications.CHANNEL_LIBRARY_PROGRESS) {
            setSmallIcon(R.drawable.ic_round_get_app_24)
            setOnlyAlertOnce(true)
            setOngoing(true)
        }
    }

    private fun progressNotification(jobs: UpdaterJobsInfo) =
        progressBuilder
            .setContentTitle(MR.strings.notification_updating.format(jobs.finishedJobs, jobs.totalJobs).toString(this))
            .setProgress(jobs.totalJobs, jobs.finishedJobs, false)
            .build()

    companion object {
        fun start(context: Context) = ForegroundWhileActiveService.start(context, AndroidLibraryService::class.java)
    }
}
