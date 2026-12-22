package dev.bunko.data.util

import com.apollographql.apollo.annotations.ApolloExperimental
import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.exception.ApolloWebSocketClosedException
import com.apollographql.apollo.network.websocket.WebSocket
import com.apollographql.apollo.network.websocket.WebSocketEngine
import com.apollographql.apollo.network.websocket.WebSocketListener
import com.diamondedge.logging.logging
import io.ktor.client.HttpClient
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.headers
import io.ktor.client.request.url
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readReason
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ApolloExperimental::class)
class KtorWebSocketEngine(
    private val client: HttpClient,
    scope: CoroutineScope,
) : WebSocketEngine {

    private val coroutineScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    override fun newWebSocket(url: String, headers: List<HttpHeader>, listener: WebSocketListener): WebSocket {
        return open(Url(url), headers, listener)
    }

    private fun open(url: Url, headers: List<HttpHeader>, listener: WebSocketListener): WebSocket {
        val newUrl = URLBuilder(url).apply {
            protocol = when (url.protocol) {
                URLProtocol.HTTPS -> URLProtocol.WSS
                URLProtocol.HTTP -> URLProtocol.WS
                URLProtocol.WS, URLProtocol.WSS -> url.protocol
                else -> throw UnsupportedOperationException("${url.protocol.name} is not a supported protocol")
            }
        }.build()
        val sendChannel = Channel<Frame>(SEND_BUFFER)
        val terminated = AtomicBoolean(false)
        fun terminate(block: () -> Unit) {
            if (terminated.compareAndSet(false, true)) block()
        }

        val connection = coroutineScope.launch {
            try {
                client.webSocket(
                    request = {
                        retry { noRetry() }
                        headers {
                            headers.forEach { append(it.name, it.value) }
                        }
                        url(newUrl)
                    },
                ) {
                    val session = this
                    val sender = launch {
                        for (frame in sendChannel) {
                            val closing = (frame as? Frame.Close)?.let { it.readReason() ?: NORMAL_CLOSE }
                            session.send(frame)
                            if (closing != null) {
                                terminate { listener.onClosed(closing.code.toInt(), closing.message) }
                                session.cancel()
                                return@launch
                            }
                        }
                    }
                    try {
                        listener.onOpen()
                        for (frame in incoming) {
                            when (frame) {
                                is Frame.Text -> listener.onMessage(frame.readText())
                                is Frame.Binary -> listener.onMessage(frame.readBytes())
                                else -> Unit
                            }
                        }
                        val closed = closedException(closeReasonOrNull(), null)
                        terminate { listener.onError(closed) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        log.warn(e) { "Websocket failed" }
                        val failure = closedException(closeReasonOrNull(), e)
                        terminate { listener.onError(failure) }
                    } finally {
                        sender.cancel()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                log.warn(e) { "Websocket could not connect" }
                terminate { listener.onError(ApolloNetworkException("Web socket communication error", e)) }
            } finally {
                sendChannel.close()
                terminate { listener.onError(ApolloNetworkException("Web socket closed", null)) }
            }
        }

        fun enqueue(frame: Frame) {
            val sent = sendChannel.trySend(frame)
            when {
                sent.isSuccess -> Unit
                sent.isClosed -> log.debug { "Websocket already closed, ${frame.frameType} frame dropped" }
                else -> {
                    log.warn { "Websocket send buffer full, closing it" }
                    terminate { listener.onError(ApolloNetworkException("Web socket send buffer full", null)) }
                    connection.cancel()
                }
            }
        }

        return object : WebSocket {
            override fun send(data: ByteArray) = enqueue(Frame.Binary(true, data))

            override fun send(text: String) = enqueue(Frame.Text(text))

            override fun close(code: Int, reason: String) = enqueue(Frame.Close(CloseReason(code.toShort(), reason)))
        }
    }

    private fun closedException(reason: CloseReason?, cause: Throwable?) =
        if (reason != null) {
            ApolloWebSocketClosedException(
                code = reason.code.toInt(),
                reason = reason.message,
                cause = cause,
            )
        } else {
            ApolloNetworkException(message = "Web socket communication error", platformCause = cause)
        }

    private suspend fun DefaultClientWebSocketSession.closeReasonOrNull(): CloseReason? {
        return try {
            closeReason.await()
        } catch (t: Throwable) {
            if (t is CancellationException) {
                throw t
            }
            null
        }
    }

    override fun close() {
        log.info { "Closing websocket engine" }
        coroutineScope.cancel()
    }

    companion object {
        private val log = logging()

        private const val SEND_BUFFER = 64

        private val NORMAL_CLOSE = CloseReason(CloseReason.Codes.NORMAL, "")
    }
}
