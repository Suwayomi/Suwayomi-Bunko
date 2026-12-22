/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import com.diamondedge.logging.logging
import dev.bunko.core.cadence.BACKGROUND_GRACE
import dev.bunko.core.cadence.Backoff
import dev.bunko.core.cadence.RECONNECT
import dev.bunko.core.di.AppScope
import dev.bunko.core.lang.lingering
import dev.bunko.domain.download.service.DownloadService
import dev.bunko.domain.library.service.LibraryUpdateService
import dev.bunko.domain.server.ServerReachability
import dev.bunko.domain.server.service.ServerPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import me.tatarka.inject.annotations.Inject
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@AppScope
@Inject
class ServerSubscriptions(
    private val serverPreferences: ServerPreferences,
    private val downloadService: DownloadService,
    private val libraryUpdateService: LibraryUpdateService,
    private val reachability: ServerReachability,
) {
    private var scope: CoroutineScope? = null
    private var wanted: Flow<Boolean> = emptyFlow()
    private var downloads: Job? = null
    private var libraryUpdates: Job? = null

    @Synchronized
    fun start(
        scope: CoroutineScope,
        foreground: StateFlow<Boolean>,
    ) {
        wanted = inUse(foreground, downloadService.isDownloading, libraryUpdateService.isUpdating)
        this.scope = scope + Dispatchers.IO
        restartDownloads()
        restartLibraryUpdates()
    }

    @Synchronized
    fun restartDownloads() {
        downloads?.cancel()
        downloads = keepSubscribed(downloadService)
    }

    @Synchronized
    fun restartLibraryUpdates() {
        libraryUpdates?.cancel()
        libraryUpdates = keepSubscribed(libraryUpdateService)
    }

    private fun keepSubscribed(subscription: ServerSubscription): Job? {
        val scope = scope ?: return null
        return combine(wanted, serverPreferences.serverUrl().values(), ::Pair)
            .mapLatest { (wanted, _) -> if (wanted) keepOpen(subscription, reachability.offline) }
            .launchIn(scope)
    }
}

internal fun inUse(
    foreground: Flow<Boolean>,
    vararg busy: Flow<Boolean>,
): Flow<Boolean> =
    combine(listOf(foreground.lingering(BACKGROUND_GRACE)) + busy) { states -> states.any { it } }
        .distinctUntilChanged()

private val log = logging("ServerSubscriptions")

internal suspend fun keepOpen(
    subscription: ServerSubscription,
    offline: StateFlow<Boolean>,
    policy: Backoff = RECONNECT,
    clock: TimeSource = TimeSource.Monotonic,
): Nothing {
    var failures = 0
    var downSince: TimeMark? = null
    subscription.connecting(stalled = false, failure = null)
    while (true) {
        val failure = try {
            subscription.subscription().collect {
                failures = 0
                downSince = null
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        val wait = policy.jittered(failures)
        failures++
        if (failures == 1) {
            log.warn(failure) { "${subscription.name} dropped, reconnecting in $wait" }
        } else {
            log.debug { "${subscription.name} dropped again (${failure?.message}), reconnecting in $wait" }
        }
        val stallAt = (downSince ?: clock.markNow().also { downSince = it }) + policy.untilCap
        val stalled = stallAt.hasPassedNow()
        subscription.connecting(stalled = stalled, failure = failure)
        coroutineScope {
            val stop = if (stalled) {
                null
            } else {
                launch {
                    delay(-stallAt.elapsedNow())
                    subscription.connecting(stalled = true, failure = failure)
                }
            }
            if (offline.value) {
                withTimeoutOrNull(policy.cap) { offline.first { !it } }
            } else {
                delay(wait)
            }
            stop?.cancel()
        }
    }
}
