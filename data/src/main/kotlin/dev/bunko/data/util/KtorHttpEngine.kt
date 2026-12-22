/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.api.http.HttpMethod
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.data.server.ANSWER_TIMEOUT
import dev.bunko.data.server.LongCall
import dev.bunko.data.server.longCall
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.util.flattenEntries
import kotlinx.coroutines.CancellationException
import okio.Buffer
import io.ktor.http.HttpMethod as KtorMethod

class KtorHttpEngine(
    private val client: HttpClient,
) : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse =
        try {
            val response = client.request(request.url) {
                method = if (request.method == HttpMethod.Get) KtorMethod.Get else KtorMethod.Post
                if (request.executionContext[LongCall] != null) longCall(silence = ANSWER_TIMEOUT)
                request.headers.filterNot { it.name.equals(HttpHeaders.ContentType, ignoreCase = true) }.forEach { header(it.name, it.value) }
                request.body?.let { body ->
                    setBody(ByteArrayContent(Buffer().also(body::writeTo).readByteArray(), ContentType.parse(body.contentType)))
                }
            }
            HttpResponse.Builder(response.status.value)
                .body(Buffer().write(response.bodyAsBytes()))
                .addHeaders(response.headers.flattenEntries().map { (name, value) -> HttpHeader(name, value) })
                .build()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw ApolloNetworkException(e.message, e)
        }

    override fun close() = Unit
}
