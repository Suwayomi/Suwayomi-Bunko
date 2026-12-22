/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.domain.prefs.testCipher
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.user.interactor.UserRefreshUI
import dev.bunko.domain.user.model.LoginData
import dev.bunko.domain.user.service.UserPreferences
import dev.bunko.domain.user.service.UserRepository
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AuthHeadersTest {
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
        val cipher = testCipher()
        server = ServerPreferences(factory.create("server"), cipher)
        user = UserPreferences(factory.create("user"), cipher)
    }

    private val headers get() = AuthHeaders(server, user, lazy { UserRefreshUI(repository, user) })

    private val origins = credentialOrigins(Url("http://example.org:4567/prefix"), "https://backup.example.org")

    @Test
    fun `the websocket payload carries the UI token only`() {
        user.uiAccessToken().set("token")
        server.auth().set(Auth.SIMPLE)
        assertNull(headers.connectionPayload())
        server.auth().set(Auth.UI)
        assertEquals(mapOf(HttpHeaders.Authorization to "token"), headers.connectionPayload())
    }

    @Test
    fun `origins compare scheme, host and port`() {
        assertTrue(origins.trusts(Url("http://example.org:4567/x")))
        assertTrue(origins.trusts(Url("https://backup.example.org:443/x")))
        assertFalse(origins.trusts(Url("http://backup.example.org:443/x")))
        assertFalse(origins.trusts(Url("https://example.org:4567/x")))
    }
}
