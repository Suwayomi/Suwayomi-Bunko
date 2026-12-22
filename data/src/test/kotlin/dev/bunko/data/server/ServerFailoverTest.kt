/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import dev.bunko.domain.server.FailoverException
import dev.bunko.domain.server.ServerOrigin

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.ConnectException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ServerFailoverTest {
    private val primary = "http://home.lan:4567".toHttpUrl()
    private val fallback = "https://example.org".toHttpUrl()

    private class Network : Interceptor {
        val down = mutableMapOf<String, () -> IOException>()
        val reached = mutableListOf<String>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val url = chain.request().url
            reached += "${url.scheme}://${url.host}:${url.port}${url.encodedPath}"
            down[url.host]?.let { throw it() }
            return Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(url.host.toResponseBody())
                .build()
        }
    }

    private val network = Network()
    private val client = OkHttpClient.Builder()
        .addInterceptor(ServerFailover(primary, fallback))
        .addInterceptor(network)
        .build()

    private fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }

    @Test
    fun `the primary answers when it is up`() {
        assertEquals("home.lan", get("http://home.lan:4567/api/graphql"))
        assertEquals(listOf("http://home.lan:4567/api/graphql"), network.reached)
    }

    @Test
    fun `an unreachable primary switches to the fallback and stays there`() {
        network.down["home.lan"] = { ConnectException("refused") }
        assertEquals("example.org", get("http://home.lan:4567/api/graphql"))
        assertEquals("example.org", get("http://home.lan:4567/api/x"))
        assertEquals(
            listOf("http://home.lan:4567/api/graphql", "https://example.org:443/api/graphql", "https://example.org:443/api/x"),
            network.reached,
        )
    }

    @Test
    fun `both down reports both`() {
        network.down["home.lan"] = { ConnectException("primary refused") }
        network.down["example.org"] = { ConnectException("fallback refused") }
        val error = assertFailsWith<FailoverException> { get("http://home.lan:4567/") }
        assertTrue("primary refused" in error.message.orEmpty() && "fallback refused" in error.message.orEmpty())
    }

    @Test
    fun `other failures are not a reason to switch`() {
        network.down["home.lan"] = { IOException("stream reset") }
        assertFailsWith<IOException> { get("http://home.lan:4567/") }
        assertEquals(listOf("http://home.lan:4567/"), network.reached)
    }

    @Test
    fun `other origins pass through`() {
        network.down["home.lan"] = { ConnectException("refused") }
        assertEquals("anilist.co", get("https://anilist.co/graphql"))
        assertFailsWith<IOException> { get("http://home.lan:9999/") }
    }

    @Test
    fun `an origin becomes the url the interceptor switches to`() {
        assertEquals("http://backup.lan:4567/".toHttpUrl(), ServerOrigin("http", "backup.lan", 4567).toHttpUrl())
        assertEquals("http://[::1]:4567/".toHttpUrl(), ServerOrigin("http", "[::1]", 4567).toHttpUrl())
        assertNull(ServerOrigin("http", "bad host", 4567).toHttpUrl())
    }
}
