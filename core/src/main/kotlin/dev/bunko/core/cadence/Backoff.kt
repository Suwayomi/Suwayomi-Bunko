/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.cadence

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

data class Backoff(
    val first: Duration,
    val cap: Duration,
    val spread: Int = 0,
) {
    init {
        require(first.isPositive() && !cap.isNegative() && spread >= 0) { "invalid backoff $this" }
    }

    val doublings: Int
        get() {
            val step = first.inWholeNanoseconds.coerceAtLeast(1)
            val total = cap.inWholeNanoseconds
            val ratio = total / step + if (total % step != 0L) 1 else 0
            return if (ratio <= 1) 0 else Long.SIZE_BITS - (ratio - 1).countLeadingZeroBits()
        }

    val attempts: Int
        get() = doublings + 1

    val untilCap: Duration
        get() = (0 until doublings).fold(Duration.ZERO) { total, failures -> total + delay(failures) }

    fun delay(failures: Int): Duration {
        var wait = first
        repeat(failures.coerceIn(0, doublings)) { wait *= 2 }
        return wait.coerceAtMost(cap)
    }

    fun jittered(
        failures: Int,
        random: Random = Random.Default,
    ): Duration {
        val wait = delay(failures)
        if (spread == 0) return wait
        val range = (wait / spread).inWholeNanoseconds
        return if (range <= 0) wait else wait + random.nextLong(range).nanoseconds
    }

    fun retry(
        failures: Int,
        random: Random = Random.Default,
    ): Duration? = if (failures < attempts) jittered(failures, random) else null
}
