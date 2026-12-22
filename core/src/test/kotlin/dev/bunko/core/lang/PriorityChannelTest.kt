/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PriorityChannelTest {
    @Test
    fun aBatchGivesAnIdleTakerItsBestFirst() =
        runTest {
            val pump = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            val channel = PriorityChannel(scope = pump, comparator = reverseOrder<Int>())
            val taken = async {
                val items = channel.iterator()
                List(4) {
                    items.hasNext()
                    items.next()
                }
            }
            runCurrent()
            channel.sendAll(listOf(0, 0, 1, -1))
            assertEquals(listOf(1, 0, 0, -1), taken.await())
            pump.cancel()
        }

    @Test
    fun singleSendsStillRankWhatWaits() =
        runTest {
            val pump = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            val channel = PriorityChannel(scope = pump, comparator = reverseOrder<Int>())
            channel.send(0)
            channel.send(2)
            channel.send(1)
            runCurrent()
            val items = channel.iterator()
            val taken = List(3) {
                items.hasNext()
                items.next()
            }
            assertEquals(listOf(2, 1, 0), taken)
            pump.cancel()
        }
}
