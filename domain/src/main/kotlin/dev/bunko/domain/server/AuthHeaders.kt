/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import com.diamondedge.logging.logging
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.user.interactor.UserRefreshUI
import dev.bunko.domain.user.service.UserPreferences
import io.ktor.http.HttpHeaders
import io.ktor.util.encodeBase64
import me.tatarka.inject.annotations.Inject

data class AuthHeader(
    val name: String,
    val value: String,
    val credential: String,
)

fun Auth.headerName(): String? =
    when (this) {
        Auth.NONE -> null
        Auth.BASIC, Auth.UI -> HttpHeaders.Authorization
        Auth.SIMPLE -> HttpHeaders.Cookie
    }

@Inject
class AuthHeaders(
    private val serverPreferences: ServerPreferences,
    private val userPreferences: UserPreferences,
    private val userRefreshUI: Lazy<UserRefreshUI>,
) {
    fun auth(): Auth = serverPreferences.auth().get()

    fun current(auth: Auth = auth()): AuthHeader? =
        when (auth) {
            Auth.NONE -> null
            Auth.BASIC -> {
                val password = serverPreferences.authPassword().get()
                val basic = "${serverPreferences.authUsername().get()}:$password".encodeBase64()
                AuthHeader(HttpHeaders.Authorization, "Basic $basic", password)
            }
            Auth.SIMPLE -> userPreferences.simpleSession().get().ifEmpty { null }?.let(::session)
            Auth.UI -> userPreferences.uiAccessToken().get().ifEmpty { null }?.let(::bearer)
        }

    suspend fun renewed(
        auth: Auth,
        used: AuthHeader?,
    ): AuthHeader? {
        val stale = used?.credential.orEmpty()
        return when (auth) {
            Auth.UI -> {
                log.warn { "Token rejected, refreshing" }
                userRefreshUI.value.recoverUI(stale)?.let(::bearer)
            }
            Auth.SIMPLE -> {
                log.warn { "Session rejected, signing in again" }
                userRefreshUI.value.recoverSimple(stale)?.let(::session)
            }
            Auth.NONE, Auth.BASIC -> null
        }
    }

    fun connectionPayload(): Map<String, String>? {
        if (auth() != Auth.UI) return null
        return userPreferences.uiAccessToken().get().ifEmpty { null }?.let { mapOf(HttpHeaders.Authorization to it) }
    }

    private fun session(id: String) = AuthHeader(HttpHeaders.Cookie, "JSESSIONID=$id", id)

    private fun bearer(token: String) = AuthHeader(HttpHeaders.Authorization, "Bearer $token", token)

    private companion object {
        val log = logging()
    }
}
