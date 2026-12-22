/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import okio.Buffer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class BoundedReadTest {
    private fun client(
        body: ByteArray,
        announce: Boolean,
    ) = HttpClient(
        MockEngine {
            val headers = if (announce) headersOf(HttpHeaders.ContentLength, body.size.toString()) else headersOf()
            respond(ByteReadChannel(body), HttpStatusCode.OK, headers)
        },
    )

    private fun copy(
        body: ByteArray,
        limit: Long,
        announce: Boolean = false,
    ): ByteArray = runBlocking {
        val sink = Buffer()
        client(body, announce).prepareGet("http://example.test/backup").execute { it.copyCappedTo(sink, limit) }
        sink.readByteArray()
    }

    @Test
    fun copiesABodyUpToTheLimit() {
        val body = Random(7).nextBytes(200_000)

        assertContentEquals(body, copy(body, body.size.toLong()))
    }

    @Test
    fun anUnannouncedBodyPastTheLimitFails() {
        assertFailsWith<ResponseTooLargeException> { copy(ByteArray(200_001), 200_000) }
    }

    @Test
    fun anAnnouncedLengthPastTheLimitFailsBeforeReading() {
        assertFailsWith<ResponseTooLargeException> { copy(ByteArray(10), 9, announce = true) }
    }
}
