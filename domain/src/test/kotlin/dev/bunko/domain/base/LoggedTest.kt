/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import dev.bunko.domain.server.ServerRejectedException
import kotlinx.coroutines.CancellationException
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.diamondedge.logging.logging
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
class LoggedTest {
    private val log = logging()

    @Test
    fun successIsTheValue() {
        assertEquals(3, log.logged({ "unused" }) { 1 + 2 }.getOrThrow())
    }

    @Test
    fun failureIsReturnedNotThrown() {
        val result = log.logged({ "Failed to save" }) { throw ServerRejectedException("no") }
        assertIs<ServerRejectedException>(result.exceptionOrNull())
    }

    @Test
    fun cancellationIsRethrown() {
        assertFailsWith<CancellationException> { log.logged({ "unused" }) { throw CancellationException("gone") } }
    }
}
