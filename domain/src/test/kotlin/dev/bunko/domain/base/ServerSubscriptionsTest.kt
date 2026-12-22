/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import dev.bunko.core.cadence.BACKGROUND_GRACE
import dev.bunko.core.cadence.Backoff
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ServerSubscriptionsTest {
    private val policy = Backoff(first = 1.seconds, cap = 8.seconds)

    private class Scripted(
        scripts: List<Pair<Int, Throwable?>>,
        private val clock: () -> Long,
    ) : ServerSubscription {
        private val pending = ArrayDeque(scripts)
        val opened = mutableListOf<Long>()
        val states = mutableListOf<String>()

        override val name = "test"

        override fun subscription(): Flow<Unit> =
            flow {
                opened += clock()
                val (items, failure) = pending.removeFirstOrNull() ?: (0 to IOException("down"))
                repeat(items) { emit(Unit) }
                failure?.let { throw it }
            }

        override fun connecting(
            stalled: Boolean,
            failure: Throwable?,
        ) {
            states += if (stalled) "stopped" else if (failure != null) "retrying" else "starting"
        }
    }

    @Test
    fun `a dropped subscription reopens after each wait, and shows as stopped once the outage reaches the backoff's span`() =
        runTest {
            val subscription = Scripted(emptyList()) { currentTime }
            val job = launch { keepOpen(subscription, MutableStateFlow(false), policy, testScheduler.timeSource) }
            advanceTimeBy((1 + 2 + 4 + 8 + 8) * 1_000L + 1)
            job.cancel()
            assertEquals(listOf(0L, 1_000, 3_000, 7_000, 15_000, 23_000), subscription.opened)
            assertEquals(listOf("starting", "retrying", "retrying", "retrying", "stopped", "stopped"), subscription.states.take(6))
        }

    @Test
    fun `an item resets the count, and a subscription that just ends is reopened too`() =
        runTest {
            val down = IOException("down")
            val subscription = Scripted(listOf(0 to down, 0 to down, 3 to null, 0 to down), clock = { currentTime })
            val job = launch { keepOpen(subscription, MutableStateFlow(false), policy, testScheduler.timeSource) }
            advanceTimeBy((1 + 2 + 1 + 2) * 1_000L + 1)
            job.cancel()
            assertEquals(listOf(0L, 1_000, 3_000, 4_000, 6_000), subscription.opened)
            assertEquals(listOf("starting", "retrying", "retrying", "starting"), subscription.states.take(4))
        }

    @Test
    fun `while the server is offline it waits for it instead of the backoff`() =
        runTest {
            val offline = MutableStateFlow(true)
            val subscription = Scripted(emptyList()) { currentTime }
            val job = launch { keepOpen(subscription, offline, policy, testScheduler.timeSource) }
            advanceTimeBy(5_000)
            assertEquals(listOf(0L), subscription.opened)
            offline.value = false
            runCurrent()
            assertEquals(listOf(0L, 5_000), subscription.opened)
            offline.value = true
            advanceTimeBy(2_000 + policy.cap.inWholeMilliseconds + 1)
            job.cancel()
            assertEquals(listOf(0L, 5_000, 7_000, 7_000 + policy.cap.inWholeMilliseconds), subscription.opened)
            assertEquals(listOf("starting", "retrying", "retrying", "stopped", "stopped"), subscription.states)
        }

    @Test
    fun `the stop shows when the outage reaches the backoff's span, even in the middle of a wait`() =
        runTest {
            val subscription = Scripted(emptyList()) { currentTime }
            val job = launch { keepOpen(subscription, MutableStateFlow(true), policy, testScheduler.timeSource) }
            val span = policy.untilCap.inWholeMilliseconds
            advanceTimeBy(span - 1)
            assertEquals(listOf("starting", "retrying"), subscription.states)
            advanceTimeBy(2)
            assertEquals(listOf("starting", "retrying", "stopped"), subscription.states)
            job.cancel()
        }

    @Test
    fun `a server known to be offline shows as stopped after as long as the backoff takes to reach its cap`() =
        runTest {
            val subscription = Scripted(emptyList()) { currentTime }
            val job = launch { keepOpen(subscription, MutableStateFlow(true), policy, testScheduler.timeSource) }
            val cap = policy.cap.inWholeMilliseconds
            advanceTimeBy(cap * 2 + 1)
            job.cancel()
            assertEquals(listOf(0L, cap, cap * 2), subscription.opened)
            assertEquals(listOf("starting", "retrying", "stopped", "stopped", "stopped"), subscription.states)
        }

    @Test
    fun `the app is in use on screen, for a grace after it, and while the server works`() =
        runTest {
            val foreground = MutableStateFlow(false)
            val downloading = MutableStateFlow(false)
            val seen = mutableListOf<Pair<Long, Boolean>>()
            val job = launch { inUse(foreground, downloading).collect { seen += currentTime to it } }
            val grace = BACKGROUND_GRACE.inWholeMilliseconds
            advanceTimeBy(grace + 1)
            foreground.value = true
            runCurrent()
            foreground.value = false
            advanceTimeBy(grace / 2)
            foreground.value = true
            runCurrent()
            foreground.value = false
            downloading.value = true
            advanceTimeBy(grace * 2)
            downloading.value = false
            runCurrent()
            job.cancel()
            val back = grace + 1 + grace / 2
            assertEquals(listOf(grace to false, grace + 1 to true, back + grace * 2 to false), seen)
        }

    @Test
    fun `a worker's process never opens a subscription`() =
        runTest {
            val wanted = inUse(MutableStateFlow(false), MutableStateFlow(false), MutableStateFlow(false))
            val values = mutableListOf<Boolean>()
            val job = launch { wanted.toList(values) }
            advanceTimeBy(BACKGROUND_GRACE.inWholeMilliseconds * 10)
            job.cancel()
            assertEquals(listOf(false), values)
        }
}
