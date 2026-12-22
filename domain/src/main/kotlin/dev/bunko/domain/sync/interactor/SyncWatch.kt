/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync.interactor

import dev.bunko.core.cadence.Backoff
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncState
import dev.bunko.domain.sync.model.SyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.tatarka.inject.annotations.Assisted
import me.tatarka.inject.annotations.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Inject
class SyncWatch(
    private val getSyncStatus: GetSyncStatus,
    private val startSync: StartSync,
    @Assisted private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow<SyncStatus?>(null)
    val status = _status.asStateFlow()

    private var watching: Job? = null

    fun look() = watch { follow() }

    fun start(onAnswer: (Result<StartSyncResult?>) -> Unit) {
        val last = _status.value
        if (last?.isRunning == true) return
        _status.value = STARTING
        watch {
            var before = last
            val answer = withContext(NonCancellable) {
                withTimeoutOrNull(LAST_SYNC_LIMIT) { getSyncStatus.await().onSuccess { before = it } }
                startSync.await()
            }
            onAnswer(answer)
            val willRun = answer.fold(
                onSuccess = { if (before?.isRunning == true) it == StartSyncResult.SUCCESS else it != StartSyncResult.SYNC_DISABLED },
                onFailure = { false },
            )
            if (!willRun) _status.value = before
            waitUntilShown(STATUS_WAIT.first)
            follow(before)
        }
    }

    private fun watch(block: suspend CoroutineScope.() -> Unit) {
        watching?.cancel()
        watching = scope.launch(block = block)
    }

    private suspend fun follow(before: SyncStatus? = null) {
        var failures = 0
        var looks = 0
        while (true) {
            getSyncStatus.await()
                .onSuccess {
                    failures = 0
                    val isOld = _status.value == STARTING && it?.startDate == before?.startDate && ++looks < GRACE_LOOKS
                    if (!isOld) _status.value = it
                }
                .onFailure { failures++ }
            val isIdle = failures == 0 && _status.value?.isRunning != true
            waitUntilShown(if (isIdle) STATUS_WAIT.cap else STATUS_WAIT.delay(failures))
        }
    }

    private suspend fun waitUntilShown(time: Duration) {
        delay(time)
        _status.subscriptionCount.first { it > 0 }
    }

    private companion object {
        val STARTING = SyncStatus(SyncState.STARTED, startDate = 0, endDate = null, errorMessage = null)
        val STATUS_WAIT = Backoff(first = 1.seconds, cap = 10.seconds)
        val LAST_SYNC_LIMIT = 5.seconds
        const val GRACE_LOOKS = 5
    }
}
