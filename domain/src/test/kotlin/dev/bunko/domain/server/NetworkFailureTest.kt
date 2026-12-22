/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetworkFailureTest {
    private fun wrapped(cause: Throwable): Throwable = IllegalStateException("GraphQL call failed", IOException("transport", cause))

    @Test
    fun `each network error is classified, also deep in the causes`() {
        val cases = mapOf(
            UnknownHostException("home.lan") to NetworkFailure.HostNotFound,
            ConnectException("Connection refused") to NetworkFailure.Refused,
            NoRouteToHostException("No route") to NetworkFailure.Refused,
            ConnectTimeoutException("Connect timeout has expired", null) to NetworkFailure.ConnectTimeout,
            SocketTimeoutException("failed to connect to /10.0.0.2 (port 4567) after 10000ms") to NetworkFailure.ConnectTimeout,
            SocketTimeoutException("Connect timed out") to NetworkFailure.ConnectTimeout,
            SocketTimeoutException("timeout") to NetworkFailure.SlowAnswer,
            HttpRequestTimeoutException("http://home.lan/api", 60_000) to NetworkFailure.SlowAnswer,
            SSLHandshakeException("trust anchor not found") to NetworkFailure.Tls,
            IOException("unexpected end of stream") to NetworkFailure.Dropped,
        )
        for ((error, kind) in cases) {
            assertEquals(kind, NetworkFailure.of(error), "$error")
            assertEquals(kind, NetworkFailure.of(wrapped(error)), "wrapped $error")
        }
        assertNull(NetworkFailure.of(IllegalStateException("not a network error")))
    }

    @Test
    fun `a connect timeout is unreachable but not retried`() {
        val unreachable = NetworkFailure.entries.filter { it.unreachable }
        assertEquals(listOf(NetworkFailure.HostNotFound, NetworkFailure.ConnectTimeout, NetworkFailure.Refused), unreachable)
        assertEquals(listOf(NetworkFailure.ConnectTimeout), NetworkFailure.entries.filterNot { it.retryable })
    }

    @Test
    fun `the failover's combined error names the host it could not find`() {
        val error = FailoverException(primary = ConnectException("refused"), fallback = UnknownHostException("backup.example.org"))
        assertEquals(NetworkFailure.HostNotFound, NetworkFailure.of(error))
        assertIs<ConnectionError.HostNotFound>(error.toConnectionError())
    }

    @Test
    fun `a cycle in the causes ends the walk`() {
        val first = IllegalStateException("first")
        val second = IllegalStateException("second", first)
        first.initCause(second)
        assertEquals(16, NetworkFailure.causes(first).count())
        assertNull(NetworkFailure.of(first))
    }

    @Test
    fun `statuses and messages`() {
        assertTrue(NetworkFailure.isAuthStatus(401) && NetworkFailure.isAuthStatus(403))
        assertFalse(NetworkFailure.isAuthStatus(404))
        assertEquals(listOf(502, 503, 504), (500..505).filter(NetworkFailure::isRetryableStatus))
        assertTrue(NetworkFailure.looksUnauthorized("Unauthorized"))
        assertTrue(NetworkFailure.looksUnauthorized("UNAUTHENTICATED: token expired"))
        assertFalse(NetworkFailure.looksUnauthorized("Forbidden source"))
        assertFalse(NetworkFailure.looksUnauthorized(null))
    }

    @Test
    fun `connection errors follow the classification`() {
        assertIs<ConnectionError.Unreachable>(wrapped(ConnectTimeoutException("x", null)).toConnectionError())
        assertIs<ConnectionError.Unreachable>(wrapped(ConnectException("refused")).toConnectionError())
        assertIs<ConnectionError.Timeout>(wrapped(SocketTimeoutException("timeout")).toConnectionError())
        assertIs<ConnectionError.Tls>(wrapped(SSLHandshakeException("bad cert")).toConnectionError())
        assertIs<ConnectionError.Other>(wrapped(IOException("reset")).toConnectionError())
        assertIs<ConnectionError.Unauthorized>(IllegalStateException("Unauthorized").toConnectionError())
    }
}
