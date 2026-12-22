/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import com.apollographql.apollo.api.ExecutionContext
import dev.bunko.domain.server.NetworkFailure
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.util.AttributeKey
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal val ANSWER_TIMEOUT = 5.minutes

internal object LongCall : ExecutionContext.Element, ExecutionContext.Key<LongCall> {
    override val key: ExecutionContext.Key<*> get() = this
}

private val LONG_CALL = AttributeKey<LongCall>("LongCall")

internal val HttpRequestBuilder.isLongCall: Boolean get() = LONG_CALL in attributes

internal fun HttpRequestBuilder.longCall(silence: Duration? = null) {
    attributes.put(LONG_CALL, LongCall)
    timeout {
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        socketTimeoutMillis = silence?.inWholeMilliseconds
    }
}

internal fun NetworkFailure.isRepeatable(longCall: Boolean): Boolean = retryable && !(longCall && this == NetworkFailure.SlowAnswer)
