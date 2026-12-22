/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import dev.bunko.core.cadence.REPLACED_CLIENT_GRACE
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class FollowingClientTest {
    private class Client(val key: String)

    @Test
    fun `a new key builds a new client, and the old one closes after the grace, before it retires`() =
        runTest {
            val keys = MutableStateFlow("a")
            val events = mutableListOf<String>()
            val clients = followingClient(
                backgroundScope,
                keys,
                build = { key -> Client(key).also { events += "build $key" } },
                close = { events += "close ${it.key}" },
                retired = { events += "retire $it" },
            )
            runCurrent()
            assertEquals("a", clients.value.key)
            keys.value = "a"
            runCurrent()
            keys.value = "b"
            runCurrent()
            assertEquals("b", clients.value.key)
            assertEquals(listOf("build a", "build b"), events)
            advanceTimeBy(REPLACED_CLIENT_GRACE.inWholeMilliseconds - 1)
            assertEquals(listOf("build a", "build b"), events)
            advanceTimeBy(2)
            assertEquals(listOf("build a", "build b", "close a", "retire a"), events)
        }

    @Test
    fun `a key that comes back builds again, and each replaced client closes`() =
        runTest {
            val keys = MutableStateFlow(1)
            val closed = mutableListOf<Int>()
            var built = 0
            val clients = followingClient(backgroundScope, keys, build = { built++; it }, close = { closed += it })
            runCurrent()
            keys.value = 2
            runCurrent()
            keys.value = 1
            runCurrent()
            assertEquals(1, clients.value)
            assertEquals(3, built)
            advanceTimeBy(REPLACED_CLIENT_GRACE.inWholeMilliseconds + 1)
            assertEquals(listOf(1, 2), closed)
        }
}
