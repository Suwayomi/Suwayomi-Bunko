/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.user

import com.apollographql.apollo.ApolloClient
import dev.bunko.core.prefs.Preference
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LoginSimpleTest {
    private val sent = mutableListOf<HttpRequestData>()

    private fun repository(
        server: String,
        respond: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): UserRepositoryImpl {
        val engine = MockEngine { request ->
            sent += request
            respond(request)
        }
        val client = HttpClient(engine) {
            expectSuccess = true
            defaultRequest { url(server) }
        }
        val apollo = ApolloClient.Builder().serverUrl("$server/api/graphql").build()
        return UserRepositoryImpl(MutableStateFlow(apollo), MutableStateFlow(client), FixedUrl(Url(server)))
    }

    private fun redirectWithSession(session: String): suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { request ->
        if (request.method == HttpMethod.Get) {
            respond("login page")
        } else {
            respond(
                "",
                HttpStatusCode.Found,
                headersOf(
                    HttpHeaders.Location to listOf("/"),
                    HttpHeaders.SetCookie to listOf("other=1; Path=/", "JSESSIONID=$session; Path=/; HttpOnly"),
                ),
            )
        }
    }

    @Test
    fun postsTheFormToLoginHtmlUnderThePathPrefix() = runBlocking {
        val repository = repository("http://example.test:4567/prefix", redirectWithSession("abc123"))

        val session = repository.loginSimple("sora", "p@ss word&=")

        assertEquals("abc123", session)
        val request = sent.last()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("http://example.test:4567/prefix/login.html", request.url.toString())
        val body = request.body as OutgoingContent.ByteArrayContent
        assertEquals(ContentType.Application.FormUrlEncoded, body.contentType?.withoutParameters())
        val form = body.bytes().decodeToString().split('&').associate { pair ->
            pair.split('=', limit = 2).map { URLDecoder.decode(it, Charsets.UTF_8) }.let { (key, value) -> key to value }
        }
        assertEquals("sora", form["user"])
        assertEquals("p@ss word&=", form["pass"])
    }

    @Test
    fun aServerWithoutPrefixGetsLoginHtmlAtTheRoot() = runBlocking {
        val repository = repository("http://example.test:4567", redirectWithSession("s"))

        repository.loginSimple("u", "p")

        assertEquals("http://example.test:4567/login.html", sent.last().url.toString())
    }

    @Test
    fun noSessionCookieIsARejectedLogin() {
        val repository = repository("http://example.test") { respond("login page", HttpStatusCode.OK) }

        assertFailsWith<SimpleLoginRejected> { runBlocking { repository.loginSimple("u", "wrong") } }
    }

    @Test
    fun theLoginPagesTokenAndSessionAreSentBack() = runBlocking {
        val repository = repository("http://example.test") { request ->
            if (request.method == HttpMethod.Get) {
                respond(
                    """<form><input type="hidden" name="csrf-token" value="t0k-en"/></form>""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.SetCookie, "JSESSIONID=form; Path=/"),
                )
            } else {
                redirectWithSession("signed-in")(request)
            }
        }

        assertEquals("signed-in", repository.loginSimple("u", "p"))
        assertEquals("JSESSIONID=form", sent.last().headers[HttpHeaders.Cookie])
        val body = (sent.last().body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
        assertEquals("user=u&pass=p&csrf-token=t0k-en", body)
    }

    @Test
    fun aSessionOnTheLoginPageIsNotALogin() {
        val repository = repository("http://example.test") {
            respond("login page", HttpStatusCode.OK, headersOf(HttpHeaders.SetCookie, "JSESSIONID=form; Path=/"))
        }

        assertFailsWith<SimpleLoginRejected> { runBlocking { repository.loginSimple("u", "wrong") } }
    }

    @Test
    fun anErrorStatusFails() {
        val repository = repository("http://example.test") { respond("", HttpStatusCode.Unauthorized) }

        val error = assertFailsWith<ResponseException> { runBlocking { repository.loginSimple("u", "p").single() } }
        assertEquals(HttpStatusCode.Unauthorized, error.response.status)
    }

    @Test
    fun anEmptySessionCookieIsNoSession() = runBlocking {
        val repository = repository("http://example.test") {
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.SetCookie, "JSESSIONID=; Path=/"))
        }
        val response = runCatching { repository.loginSimple("u", "p").single() }

        assertNull(response.getOrNull())
    }

    private class FixedUrl(
        private val url: Url,
    ) : Preference<Url> {
        override fun key() = "server_url"

        override fun get() = url

        override fun set(value: Url) = Unit

        override fun isSet() = true

        override fun delete() = Unit

        override fun defaultValue() = url

        override fun changes(): Flow<Url> = emptyFlow()

        override fun stateIn(scope: CoroutineScope): StateFlow<Url> = MutableStateFlow(url)
    }
}
