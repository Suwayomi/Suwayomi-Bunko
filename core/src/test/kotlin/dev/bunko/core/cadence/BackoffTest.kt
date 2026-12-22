/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.cadence

import dev.bunko.core.axiom.DISCORD_ACTIVITY_UPDATES
import dev.bunko.core.axiom.DISCORD_ACTIVITY_WINDOW
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

class BackoffTest {
    private fun waits(
        policy: Backoff,
        n: Int,
    ): List<Long> = (0 until n).map { policy.delay(it).inWholeMilliseconds }

    @Test
    fun `waits double from the first and stop at the cap`() {
        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 16_000, 20_000, 20_000, 20_000), waits(RECONNECT, 8))
        assertEquals(listOf(5_000L, 10_000, 20_000, 40_000, 80_000, 160_000, 300_000, 300_000), waits(DISCORD_RECONNECT, 8))
        assertEquals(RECONNECT.cap, RECONNECT.delay(Int.MAX_VALUE))
        assertEquals(RECONNECT.first, RECONNECT.delay(-1))
        val tiny = Backoff(first = 1.nanoseconds, cap = Duration.INFINITE)
        val far = tiny.delay(200)
        assertTrue(far.isPositive() && far >= tiny.delay(62) && far <= tiny.cap)
    }

    @Test
    fun `a policy retries until its wait first reaches the cap`() {
        assertEquals(listOf(500L, 1_000), waits(GRAPHQL_RETRY, GRAPHQL_RETRY.attempts))
        assertEquals(listOf(2_000L, 4_000), waits(HTTP_RETRY, HTTP_RETRY.attempts))
        assertEquals(6, RECONNECT.attempts)
        assertEquals(7, DISCORD_RECONNECT.attempts)
        assertTrue(GRAPHQL_RETRY.retry(1) != null)
        assertNull(GRAPHQL_RETRY.retry(2))
        assertEquals(1, Backoff(1.seconds, 1.seconds).attempts)
        val under = Backoff(1.seconds, Duration.ZERO)
        assertEquals(1, under.attempts)
        assertEquals(Duration.ZERO, under.delay(0))
        assertEquals(2, Backoff(1.seconds, 1.seconds + 1.nanoseconds).attempts)
        assertEquals(31.seconds, RECONNECT.untilCap)
        assertEquals(500.milliseconds, GRAPHQL_RETRY.untilCap)
        assertEquals(Duration.ZERO, Backoff(1.seconds, 1.seconds).untilCap)
    }

    @Test
    fun `jitter stays inside its share`() {
        assertEquals(1.seconds, GRAPHQL_RETRY.jittered(1))
        val random = Random(7)
        repeat(8) { failures ->
            val low = RECONNECT.delay(failures)
            val wait = RECONNECT.jittered(failures, random)
            assertTrue(wait >= low && wait < low + low / RECONNECT.spread, "$wait for $low")
        }
        val rolls = (0 until 32).map { HTTP_RETRY.jittered(0, random) }.toSet()
        assertTrue(rolls.size > 1)
        assertTrue(rolls.all { it >= 2.seconds && it < 2.seconds + 250.seconds / 1000 })
    }

    @Test
    fun `a backoff needs a positive first wait`() {
        assertFailsWith<IllegalArgumentException> { Backoff(Duration.ZERO, 1.seconds) }
        assertFailsWith<IllegalArgumentException> { Backoff(1.seconds, 1.minutes, spread = -1) }
    }

    @Test
    fun `discord gets its rate`() {
        assertEquals(4.seconds, DISCORD_SEND_GAP)
        assertTrue(DISCORD_SEND_GAP * DISCORD_ACTIVITY_UPDATES <= DISCORD_ACTIVITY_WINDOW)
    }
}
