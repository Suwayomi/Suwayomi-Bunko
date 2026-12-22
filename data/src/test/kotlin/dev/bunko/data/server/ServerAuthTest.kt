/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.core.prefs.AesGcmCipher
import dev.bunko.domain.server.AuthHeaders
import dev.bunko.domain.server.credentialOrigins
import dev.bunko.domain.server.headerName
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.user.interactor.UserRefreshUI
import dev.bunko.domain.user.model.LoginData
import dev.bunko.domain.user.service.UserPreferences
import dev.bunko.domain.user.service.UserRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertNull
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
class ServerAuthTest {
    private lateinit var server: ServerPreferences
    private lateinit var user: UserPreferences
    private var refreshes = 0

    private val repository =
        object : UserRepository {
            override suspend fun loginUI(
                username: String,
                password: String,
            ): LoginData = error("not used")

            override suspend fun refreshUI(refreshToken: String): String = "renewed".also { refreshes++ }

            override suspend fun loginSimple(
                username: String,
                password: String,
            ): String = error("not used")
        }

    @Before
    fun setUp() {
        val factory = PreferenceStoreFactory(RuntimeEnvironment.getApplication())
        val cipher = AesGcmCipher { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        server = ServerPreferences(factory.create("server"), cipher)
        user = UserPreferences(factory.create("user"), cipher)
    }

    private val headers get() = AuthHeaders(server, user, lazy { UserRefreshUI(repository, user) })

    private val origins = credentialOrigins(Url("http://example.org:4567/prefix"), "https://backup.example.org")

    private fun client(
        auth: Auth,
        accepted: String? = null,
        seen: MutableList<Pair<Url, String?>>,
    ): HttpClient {
        server.auth().set(auth)
        return HttpClient(
            MockEngine { request ->
                val sent = request.headers[auth.headerName() ?: HttpHeaders.Authorization]
                seen += request.url to sent
                val ok = accepted == null || sent == accepted
                respond("", if (ok) HttpStatusCode.OK else HttpStatusCode.Unauthorized)
            },
        ) {
            install(ServerAuth) {
                this.headers = this@ServerAuthTest.headers
                this.origins = this@ServerAuthTest.origins
            }
        }
    }

    @Test
    fun `credentials go only to the server's own scheme, host and port`() =
        runBlocking {
            server.authUsername().set("sora")
            server.authPassword().set("pa:ss")
            val seen = mutableListOf<Pair<Url, String?>>()
            val client = client(Auth.BASIC, seen = seen)
            val urls =
                listOf(
                    "http://example.org:4567/api/graphql" to true,
                    "http://EXAMPLE.org:4567/api" to true,
                    "https://backup.example.org/api" to true,
                    "https://example.org:4567/api" to false,
                    "http://example.org:4568/api" to false,
                    "http://example.org/api" to false,
                    "http://backup.example.org/api" to false,
                    "https://cdn.example.net/cover.jpg" to false,
                )
            urls.forEach { (url, _) -> client.get(url) }
            val basic = "Basic " + "sora:pa:ss".encodeToByteArray().let { java.util.Base64.getEncoder().encodeToString(it) }
            urls.zip(seen).forEach { (expected, actual) ->
                assertEquals(if (expected.second) basic else null, actual.second, expected.first)
            }
        }

    @Test
    fun `an untrusted request loses an auth header set by the caller`() =
        runBlocking {
            user.simpleSession().set("abc")
            val seen = mutableListOf<Pair<Url, String?>>()
            client(Auth.SIMPLE, seen = seen).get("http://other.example.org:4567/") {
                header(HttpHeaders.Cookie, "JSESSIONID=leak")
            }
            client(Auth.SIMPLE, seen = seen).get("http://example.org:4567/api")
            assertNull(seen[0].second)
            assertEquals("JSESSIONID=abc", seen[1].second)
        }

    @Test
    fun `a rejected token is refreshed once and the request repeated`() =
        runBlocking {
            user.uiAccessToken().set("stale")
            user.uiRefreshToken().set("refresh")
            val seen = mutableListOf<Pair<Url, String?>>()
            val response = client(Auth.UI, accepted = "Bearer renewed", seen = seen).get("http://example.org:4567/api")
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(listOf("Bearer stale", "Bearer renewed"), seen.map { it.second })
            assertEquals("renewed", user.uiAccessToken().get())
            assertEquals(1, refreshes)
        }

}
