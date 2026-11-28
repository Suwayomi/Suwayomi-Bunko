/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android.data.offline

import android.content.Context
import dev.bunko.android.AppComponent
import dev.bunko.android.R
import dev.bunko.android.data.notification.Notifications
import dev.bunko.android.data.service.ForegroundWhileActiveService
import dev.bunko.android.util.notification
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.desc.desc

class OfflineDownloadService : ForegroundWhileActiveService() {
    override val notificationId = Notifications.ID_OFFLINE_RUNNING

    override val isActive by lazy { AppComponent.getInstance(applicationContext).offlineChapters.active }

    override fun currentNotification() =
        notification(Notifications.CHANNEL_DOWNLOADER_RUNNING) {
            setContentTitle(MR.strings.offline_saving.desc().toString(this@OfflineDownloadService))
            setSmallIcon(R.drawable.ic_round_get_app_24)
            setOngoing(true)
        }

    companion object {
        fun start(context: Context) = ForegroundWhileActiveService.start(context, OfflineDownloadService::class.java)
    }
}
