/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.client.plugins.ResponseException

sealed interface ConnectionError {
    val detail: String

    data class Unauthorized(
        override val detail: String,
    ) : ConnectionError

    data class HostNotFound(
        override val detail: String,
    ) : ConnectionError

    data class Unreachable(
        override val detail: String,
    ) : ConnectionError

    data class Timeout(
        override val detail: String,
    ) : ConnectionError

    data class Tls(
        override val detail: String,
    ) : ConnectionError

    data class NotSuwayomi(
        override val detail: String,
    ) : ConnectionError

    data class Other(
        override val detail: String,
    ) : ConnectionError
}

val ConnectionError.isNetwork: Boolean
    get() = this is ConnectionError.HostNotFound ||
        this is ConnectionError.Unreachable ||
        this is ConnectionError.Timeout ||
        this is ConnectionError.Tls

fun Throwable.toConnectionError(): ConnectionError {
    val chain = NetworkFailure.causes(this).toList()
    val detail = chain.firstOrNull { it is FailoverException }?.message
        ?: chain.lastOrNull { !it.message.isNullOrBlank() }?.message
        ?: toString()
    val status = chain.firstNotNullOfOrNull { (it as? ResponseException)?.response?.status?.value }
    return when {
        status != null && NetworkFailure.isAuthStatus(status) -> ConnectionError.Unauthorized(detail)
        chain.any { it is ServerUnauthorizedException } -> ConnectionError.Unauthorized(detail)
        chain.any { NetworkFailure.looksUnauthorized(it.message) } -> ConnectionError.Unauthorized(detail)
        status == 404 -> ConnectionError.NotSuwayomi(detail)
        else -> when (NetworkFailure.of(this)) {
            NetworkFailure.HostNotFound -> ConnectionError.HostNotFound(detail)
            NetworkFailure.Tls -> ConnectionError.Tls(detail)
            NetworkFailure.ConnectTimeout, NetworkFailure.Refused -> ConnectionError.Unreachable(detail)
            NetworkFailure.SlowAnswer -> ConnectionError.Timeout(detail)
            NetworkFailure.Dropped, null -> ConnectionError.Other(detail)
        }
    }
}
