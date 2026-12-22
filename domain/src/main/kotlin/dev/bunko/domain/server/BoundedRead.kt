/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readRemaining
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import okio.BufferedSink

class ResponseTooLargeException(limit: Long) : IOException("response exceeds $limit bytes")

// a hostile server can stream an endless body; an IOException fails the download instead of OOM-killing the app
suspend fun HttpResponse.readBytesCapped(limit: Long): ByteArray {
    contentLength()?.let { if (it > limit) throw ResponseTooLargeException(limit) }
    return bodyAsChannel().readBytesCapped(limit)
}

suspend fun ByteReadChannel.readBytesCapped(limit: Long): ByteArray {
    val bytes = readRemaining(limit + 1).readByteArray()
    if (bytes.size > limit) throw ResponseTooLargeException(limit)
    return bytes
}

suspend fun HttpResponse.copyCappedTo(
    sink: BufferedSink,
    limit: Long,
) {
    contentLength()?.let { if (it > limit) throw ResponseTooLargeException(limit) }
    val channel = bodyAsChannel()
    val buffer = ByteArray(COPY_CHUNK)
    var total = 0L
    while (true) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read == -1) break
        total += read
        if (total > limit) throw ResponseTooLargeException(limit)
        sink.write(buffer, 0, read)
    }
}

private const val COPY_CHUNK = 64 * 1024
