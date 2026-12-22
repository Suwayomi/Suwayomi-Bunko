/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class NetworkFailure(
    val unreachable: Boolean,
    val retryable: Boolean,
) {
    HostNotFound(unreachable = true, retryable = true),

    ConnectTimeout(unreachable = true, retryable = false),

    Refused(unreachable = true, retryable = true),

    Tls(unreachable = false, retryable = true),

    SlowAnswer(unreachable = false, retryable = true),

    Dropped(unreachable = false, retryable = true),
    ;

    companion object {
        val AUTH_STATUS: Set<Int> = setOf(401, 403)

        val RETRYABLE_STATUS: Set<Int> = setOf(502, 503, 504)

        val AUTH_WS_CLOSE_CODES: Set<Int> = setOf(4401, 4403)

        private const val MAX_CAUSE_DEPTH = 16

        fun causes(error: Throwable): Sequence<Throwable> =
            generateSequence(error) { it.cause.takeIf { cause -> cause !== it } }.take(MAX_CAUSE_DEPTH)

        fun of(error: Throwable): NetworkFailure? {
            val chain = causes(error).toList()
            return when {
                chain.any { it is UnknownHostException } -> HostNotFound
                chain.any { it is SSLException } -> Tls
                chain.any { it.isConnectTimeout() } -> ConnectTimeout
                chain.any { it is ConnectException || it is NoRouteToHostException } -> Refused
                chain.any { it is SocketTimeoutException || it is HttpRequestTimeoutException } -> SlowAnswer
                chain.any { it is IOException } -> Dropped
                else -> null
            }
        }

        fun isAuthStatus(status: Int): Boolean = status in AUTH_STATUS

        fun isRetryableStatus(status: Int): Boolean = status in RETRYABLE_STATUS

        fun looksUnauthorized(message: String?): Boolean =
            message != null && (message.contains("unauthorized", ignoreCase = true) || message.contains("unauthenticated", ignoreCase = true))

        private fun Throwable.isConnectTimeout(): Boolean =
            this is ConnectTimeoutException ||
                (this is SocketTimeoutException && message.orEmpty().contains("connect", ignoreCase = true))
    }
}
