/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import com.apollographql.apollo.annotations.ApolloExperimental
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.network.websocket.WebSocketListener
import dev.bunko.core.cadence.Backoff
import dev.bunko.data.server.retryIdempotent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.get
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.ConnectException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ApolloExperimental::class)
@RunWith(RobolectricTestRunner::class)
class KtorWebSocketEngineTest {
    private val policy = Backoff(first = 1.milliseconds, cap = 2.milliseconds)

    private fun refusing(attempts: AtomicInteger) =
        HttpClient(MockEngine { attempts.incrementAndGet(); throw ConnectException("refused") }) {
            retryIdempotent(policy)
            install(WebSockets)
        }

    @Test
    fun `a GET is retried, but a websocket is opened once, since keepOpen is its one retry`() =
        runBlocking {
            val gets = AtomicInteger()
            refusing(gets).use { client ->
                assertFailsWith<ConnectException> { client.get("http://localhost/api/graphql") }
            }
            assertEquals(1 + policy.attempts, gets.get())

            val opens = AtomicInteger()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val failed = CompletableDeferred<ApolloException>()
            refusing(opens).use { client ->
                KtorWebSocketEngine(client, scope).newWebSocket(
                    "http://localhost/api/graphql",
                    emptyList(),
                    object : WebSocketListener {
                        override fun onOpen() = Unit

                        override fun onMessage(text: String) = Unit

                        override fun onMessage(data: ByteArray) = Unit

                        override fun onError(cause: ApolloException) {
                            failed.complete(cause)
                        }

                        override fun onClosed(
                            code: Int?,
                            reason: String?,
                        ) = Unit
                    },
                )
                withTimeout(5.seconds) { failed.await() }
            }
            scope.cancel()
            assertEquals(1, opens.get())
        }

    @Test
    fun `closing the engine leaves the scope it was given alive`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        HttpClient(MockEngine { throw ConnectException("refused") }) { install(WebSockets) }.use { client ->
            KtorWebSocketEngine(client, scope).close()
        }
        assertTrue(scope.isActive)
        scope.cancel()
    }
}
