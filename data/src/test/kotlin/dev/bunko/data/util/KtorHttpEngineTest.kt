/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import com.apollographql.apollo.api.http.ByteStringHttpBody
import com.apollographql.apollo.api.http.HttpMethod
import com.apollographql.apollo.api.http.HttpRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class KtorHttpEngineTest {
    private val gzip = byteArrayOf(0x1f, 0x8b.toByte(), 0x08, 0x00, 0xff.toByte(), 0xc3.toByte())

    @Test
    fun aBinaryBodyIsSentAndReadUnchanged() = runBlocking {
        var sent = byteArrayOf()
        var type = ""
        val client = HttpClient(
            MockEngine { request ->
                val body = request.body as OutgoingContent.ByteArrayContent
                sent = body.bytes()
                type = body.contentType.toString()
                respond(gzip)
            },
        )
        val request = HttpRequest.Builder(HttpMethod.Post, "http://server.test/api/graphql")
            .body(ByteStringHttpBody("multipart/form-data; boundary=x", gzip.toByteString()))
            .build()

        val response = KtorHttpEngine(client).execute(request)

        assertContentEquals(gzip, sent)
        assertEquals("multipart/form-data; boundary=x", type)
        assertContentEquals(gzip, response.body!!.readByteArray())
    }
}
