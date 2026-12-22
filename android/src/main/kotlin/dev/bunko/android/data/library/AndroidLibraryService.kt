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
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.format
import dev.bunko.android.AppComponent

class AndroidLibraryService : ForegroundWhileActiveService() {
    override val notificationId = Notifications.ID_LIBRARY_PROGRESS

    private val updates by lazy { AppComponent.getInstance(applicationContext).libraryUpdateService }

    override val isActive by lazy { updates.isUpdating }

    override fun currentNotification() = progressNotification(updates.jobsInfo.value)

    override suspend fun postProgress() {
        updates.jobsInfo.collect { if (it.isRunning) notify(progressNotification(it)) }
    }

    private val progressBuilder by lazy {
        notificationBuilder(Notifications.CHANNEL_LIBRARY_PROGRESS) {
            setSmallIcon(R.drawable.ic_round_sync_24)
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
