/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android.data.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.diamondedge.logging.logging
import dev.bunko.android.util.notificationManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

abstract class ForegroundWhileActiveService : Service() {
    private val scope = MainScope()
    private var session: Job? = null

    protected abstract val notificationId: Int

    protected abstract val isActive: Flow<Boolean>

    protected abstract fun currentNotification(): Notification

    protected open suspend fun postProgress() = Unit

    protected fun notify(notification: Notification) {
        notificationManager.notify(notificationId, notification)
    }

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        try {
            startForeground(notificationId, currentNotification())
        } catch (e: IllegalStateException) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        session?.cancel()
        session = scope.launch {
            val progress = launch { postProgress() }
            isActive.first { !it }
            progress.cancel()
            ServiceCompat.stopForeground(this@ForegroundWhileActiveService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val log = logging()

        fun start(
            context: Context,
            service: Class<out ForegroundWhileActiveService>,
        ) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, service)) }
                .onFailure { log.warn(it) { "${service.simpleName} not started; progress shows in the app only" } }
        }
    }
}
