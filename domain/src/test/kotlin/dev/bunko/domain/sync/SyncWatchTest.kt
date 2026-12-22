/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync

import dev.bunko.domain.sync.interactor.GetSyncStatus
import dev.bunko.domain.sync.interactor.StartSync
import dev.bunko.domain.sync.interactor.SyncWatch
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncState
import dev.bunko.domain.sync.model.SyncStatus
import dev.bunko.domain.sync.service.SyncRepository
import dev.bunko.domain.unused
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SyncWatchTest {
    private enum class Request { STATUS, START }

    private var last: SyncStatus? = syncRun(1, SyncState.SUCCESS)
    private var result: StartSyncResult? = StartSyncResult.SUCCESS
    private var failing = emptySet<Request>()
    private var latency = Duration.ZERO
    private var starts = 0
    private val asked = mutableListOf<Duration>()
    private val answers = mutableListOf<Result<StartSyncResult?>>()

    private fun syncRun(
        id: Int,
        state: SyncState,
    ): SyncStatus {
        val start = id * 60_000L
        val finished = state == SyncState.SUCCESS || state == SyncState.ERROR
        return SyncStatus(state, start, endDate = if (finished) start + 5_000 else null, errorMessage = null)
    }

    private inner class Server(private val test: TestScope) : SyncRepository by unused() {
        private fun reach(request: Request) {
            if (request in failing) throw IOException("unreachable")
        }

        override suspend fun lastStatus(): SyncStatus? {
            asked += test.currentTime.milliseconds
            reach(Request.STATUS)
            return last.also { delay(latency) }
        }

        override suspend fun start(): StartSyncResult? {
            reach(Request.START)
            starts++
            return result.also { delay(latency) }
        }
    }

    private fun TestScope.screen(): CoroutineScope = backgroundScope + Job(backgroundScope.coroutineContext.job)

    private fun TestScope.opened(screen: CoroutineScope = screen()): SyncWatch {
        val server = Server(this)
        val watch = SyncWatch(GetSyncStatus(server), StartSync(server), screen)
        screen.launch { watch.status.collect { } }
        watch.look()
        runCurrent()
        return watch
    }

    private fun TestScope.press(watch: SyncWatch) {
        watch.start { answers += it }
        runCurrent()
    }

    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    private val SyncWatch.isRunning
        get() = status.value?.isRunning == true

    private fun askedLater() = asked.filter { it.isPositive() }

    @Test
    fun `a sync is followed while the server is away, asking less and less often`() =
        runTest {
            last = syncRun(1, SyncState.DOWNLOADING)
            val watch = opened()
            failing = Request.entries.toSet()
            pass(36.seconds)
            assertEquals(listOf(1.seconds, 3.seconds, 7.seconds, 15.seconds, 25.seconds, 35.seconds), askedLater())
            assertEquals(syncRun(1, SyncState.DOWNLOADING), watch.status.value)

            failing = emptySet()
            last = syncRun(1, SyncState.UPLOADING)
            pass(10.seconds)
            assertEquals(syncRun(1, SyncState.UPLOADING), watch.status.value)
            last = syncRun(1, SyncState.SUCCESS)
            pass(30.seconds)
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)
            assertEquals(listOf(45, 46, 47, 57, 67).map { it.seconds }, askedLater().drop(6))
        }

    @Test
    fun `without a sync the server is asked every ten seconds, and one it starts by itself shows`() =
        runTest {
            val watch = opened()
            pass(25.seconds)
            assertEquals(listOf(10.seconds, 20.seconds), askedLater())

            last = syncRun(2, SyncState.DOWNLOADING)
            pass(5.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
            pass(2.seconds)
            assertEquals(listOf(10, 20, 30, 31, 32).map { it.seconds }, askedLater())
        }

    @Test
    fun `the running sync shows soon after the first request failed`() =
        runTest {
            last = syncRun(1, SyncState.DOWNLOADING)
            failing = Request.entries.toSet()
            val watch = opened()
            failing = emptySet()
            pass(2.seconds)
            assertEquals(syncRun(1, SyncState.DOWNLOADING), watch.status.value)
            assertEquals(listOf(2.seconds), askedLater())
        }

    @Test
    fun `without a sync and with the server away, it is asked less and less often`() =
        runTest {
            opened()
            failing = Request.entries.toSet()
            pass(45.seconds)
            assertEquals(listOf(10, 12, 16, 24, 34, 44).map { it.seconds }, askedLater())

            failing = emptySet()
            pass(30.seconds)
            assertEquals(listOf(54, 64, 74).map { it.seconds }, askedLater().drop(6))
        }

    @Test
    fun `only what changed is passed on`() =
        runTest {
            last = syncRun(1, SyncState.DOWNLOADING)
            val watch = opened()
            val shown = mutableListOf<SyncStatus?>()
            backgroundScope.launch { watch.status.collect { shown += it } }
            repeat(5) {
                last = last?.copy()
                pass(1.seconds)
            }
            last = syncRun(1, SyncState.SUCCESS)
            pass(1.seconds)
            last = last?.copy()
            pass(30.seconds)
            assertEquals(listOf<SyncStatus?>(syncRun(1, SyncState.DOWNLOADING), syncRun(1, SyncState.SUCCESS)), shown)
        }

    @Test
    fun `a started sync shows although it begins after the first requests`() =
        runTest {
            last = null
            val watch = opened()
            press(watch)
            pass(2.seconds)
            assertTrue(watch.isRunning)

            last = syncRun(1, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(1, SyncState.DOWNLOADING), watch.status.value)
            last = syncRun(1, SyncState.SUCCESS)
            pass(1.seconds)
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)
        }

    @Test
    fun `a sync that ended since the screen opened isn't taken for the new one`() =
        runTest {
            val watch = opened()
            last = syncRun(2, SyncState.SUCCESS)
            press(watch)
            pass(1.seconds)
            assertTrue(watch.isRunning)

            last = syncRun(3, SyncState.MERGING)
            pass(1.seconds)
            assertEquals(syncRun(3, SyncState.MERGING), watch.status.value)
        }

    @Test
    fun `a sync that is over before the first request shows how it went`() =
        runTest {
            val watch = opened()
            press(watch)
            last = syncRun(2, SyncState.SUCCESS)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.SUCCESS), watch.status.value)
            pass(20.seconds)
            assertEquals(listOf(1, 11, 21).map { it.seconds }, askedLater())
        }

    @Test
    fun `a sync shows that is older than the last one by the server's clock`() =
        runTest {
            last = syncRun(5, SyncState.SUCCESS)
            val watch = opened()
            press(watch)
            last = syncRun(2, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `the new sync is awaited when the running one ends right before the start`() =
        runTest {
            val watch = opened()
            last = syncRun(2, SyncState.UPLOADING)
            press(watch)
            last = syncRun(2, SyncState.SUCCESS)
            pass(1.seconds)
            assertTrue(watch.isRunning)

            last = syncRun(3, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(3, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `a sync that was started elsewhere is awaited while it doesn't show yet`() =
        runTest {
            val watch = opened()
            result = StartSyncResult.SYNC_IN_PROGRESS
            press(watch)
            pass(1.seconds)
            assertTrue(watch.isRunning)

            last = syncRun(2, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `another sync can be started when none begins within five seconds`() =
        runTest {
            val watch = opened()
            press(watch)
            pass(4.seconds)
            assertTrue(watch.isRunning)
            pass(1.seconds)
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)
            pass(20.seconds)
            assertEquals(listOf(1, 2, 3, 4, 5, 15, 25).map { it.seconds }, askedLater())

            press(watch)
            assertEquals(2, starts)
            assertTrue(watch.isRunning)
        }

    @Test
    fun `a sync that begins after those five seconds shows`() =
        runTest {
            val watch = opened()
            press(watch)
            pass(5.seconds)
            last = syncRun(2, SyncState.MERGING)
            pass(10.seconds)
            assertEquals(syncRun(2, SyncState.MERGING), watch.status.value)
        }

    @Test
    fun `the wait for the new sync goes on when the server goes away right after the start`() =
        runTest {
            val watch = opened()
            press(watch)
            failing = Request.entries.toSet()
            pass(20.seconds)
            failing = emptySet()
            pass(6.seconds)
            assertEquals(listOf(1.seconds, 3.seconds, 7.seconds, 15.seconds, 25.seconds, 26.seconds), askedLater())
            assertTrue(watch.isRunning)

            last = syncRun(2, SyncState.RESTORING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.RESTORING), watch.status.value)
        }

    @Test
    fun `the sync starts even when the last one can't be asked for`() =
        runTest {
            val watch = opened()
            failing = setOf(Request.STATUS)
            press(watch)
            assertEquals(1, starts)
            assertEquals(StartSyncResult.SUCCESS, answers.single().getOrThrow())

            failing = emptySet()
            pass(1.seconds)
            assertTrue(watch.isRunning)
            last = syncRun(2, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `the sync that is already running is followed`() =
        runTest {
            val watch = opened()
            last = syncRun(2, SyncState.DOWNLOADING)
            result = StartSyncResult.SYNC_IN_PROGRESS
            press(watch)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)

            last = syncRun(2, SyncState.SUCCESS)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.SUCCESS), watch.status.value)
            pass(20.seconds)
            assertEquals(listOf(1, 11, 21).map { it.seconds }, askedLater())
        }

    @Test
    fun `the last sync is asked for five seconds at most before the start`() =
        runTest {
            val watch = opened()
            latency = 1.minutes
            press(watch)
            latency = Duration.ZERO
            pass(4.seconds)
            assertEquals(0, starts)
            pass(1.seconds)
            assertEquals(1, starts)

            pass(1.seconds)
            assertTrue(watch.isRunning)
            last = syncRun(2, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `a sync whose start was never answered shows`() =
        runTest {
            val watch = opened()
            failing = setOf(Request.START)
            press(watch)
            assertTrue(answers.single().isFailure)

            last = syncRun(2, SyncState.DOWNLOADING)
            pass(1.seconds)
            assertEquals(syncRun(2, SyncState.DOWNLOADING), watch.status.value)
        }

    @Test
    fun `a sync that can't be started gives the reason, and the last one shows again`() =
        runTest {
            val watch = opened()
            failing = Request.entries.toSet()
            press(watch)
            assertEquals("unreachable", answers.single().exceptionOrNull()?.message)
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)

            failing = setOf(Request.START)
            last = syncRun(2, SyncState.SUCCESS)
            press(watch)
            assertEquals(2, answers.count { it.isFailure })
            assertEquals(syncRun(2, SyncState.SUCCESS), watch.status.value)
            pass(20.seconds)
            assertEquals(syncRun(2, SyncState.SUCCESS), watch.status.value)
            assertEquals(listOf(1.seconds, 11.seconds), askedLater())
        }

    @Test
    fun `no sync is awaited when the server has them turned off`() =
        runTest {
            val watch = opened()
            result = StartSyncResult.SYNC_DISABLED
            press(watch)
            assertEquals(StartSyncResult.SYNC_DISABLED, answers.single().getOrThrow())
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)
            pass(20.seconds)
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)
            assertEquals(listOf(1.seconds, 11.seconds), askedLater())
        }

    @Test
    fun `two presses start one sync and ask once a second`() =
        runTest {
            val watch = opened()
            watch.start { answers += it }
            press(watch)
            last = syncRun(2, SyncState.DOWNLOADING)
            pass(3.seconds)
            press(watch)
            pass(3.seconds)
            assertEquals(1, starts)
            assertEquals((1..6).map { it.seconds }, askedLater())
        }

    @Test
    fun `a press between two requests leaves it at one a second`() =
        runTest {
            val watch = opened()
            pass(7.seconds)
            press(watch)
            last = syncRun(2, SyncState.DOWNLOADING)
            pass(5.seconds)
            assertEquals(listOf(0, 7, 8, 9, 10, 11, 12).map { it.seconds }, asked)
        }

    @Test
    fun `what was asked for before the start is ignored`() =
        runTest {
            latency = 500.milliseconds
            val watch = opened()
            latency = Duration.ZERO
            press(watch)
            pass(500.milliseconds)
            assertTrue(watch.isRunning)
        }

    @Test
    fun `nothing is asked once the screen is left`() =
        runTest {
            last = syncRun(1, SyncState.DOWNLOADING)
            val screen = screen()
            opened(screen)
            pass(2.seconds)
            screen.cancel()
            pass(1.minutes)
            assertEquals(listOf(1.seconds, 2.seconds), askedLater())
        }

    @Test
    fun `the sync starts even when the screen is left right after the press`() =
        runTest {
            val screen = screen()
            val watch = opened(screen)
            latency = 1.seconds
            press(watch)
            screen.cancel()
            pass(1.minutes)
            assertEquals(1, starts)
            assertEquals(emptyList(), askedLater())
        }

    @Test
    fun `nothing is asked while the status isn't on screen`() =
        runTest {
            last = syncRun(1, SyncState.DOWNLOADING)
            val server = Server(this)
            val watch = SyncWatch(GetSyncStatus(server), StartSync(server), screen())
            val shown = backgroundScope.launch { watch.status.collect { } }
            watch.look()
            pass(2.seconds)
            failing = Request.entries.toSet()
            shown.cancel()
            pass(1.minutes)
            assertEquals(listOf(1.seconds, 2.seconds), askedLater())

            failing = emptySet()
            last = syncRun(1, SyncState.SUCCESS)
            val shownAgain = backgroundScope.launch { watch.status.collect { } }
            runCurrent()
            assertEquals(syncRun(1, SyncState.SUCCESS), watch.status.value)

            shownAgain.cancel()
            pass(1.minutes)
            assertEquals(listOf(1, 2, 62).map { it.seconds }, askedLater())
        }
}
