/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.user

import dev.bunko.data.util.mutate
import dev.bunko.data.ApolloAppClientNoAuth
import dev.bunko.data.graphql.LoginMutation
import dev.bunko.data.graphql.RefreshAccessTokenMutation
import dev.bunko.core.prefs.Preference
import dev.bunko.domain.server.HttpNoAuth
import dev.bunko.domain.server.model.serverResource
import dev.bunko.domain.user.model.LoginData
import dev.bunko.domain.user.service.UserRepository
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.isSuccess
import io.ktor.http.parameters

class UserRepositoryImpl(
    private val apolloNoAuth: ApolloAppClientNoAuth,
    private val httpNoAuth: HttpNoAuth,
    private val serverUrl: Preference<Url>,
) : UserRepository {
    override suspend fun loginUI(username: String, password: String): LoginData {
        val login = apolloNoAuth.mutate(LoginMutation(username, password)).login
        return LoginData(login.refreshToken, login.accessToken)
    }

    override suspend fun refreshUI(refreshToken: String): String =
        apolloNoAuth.mutate(RefreshAccessTokenMutation(refreshToken)).refreshToken.accessToken

    override suspend fun loginSimple(username: String, password: String): String {
        val client = httpNoAuth.value
        val loginPage = serverResource(serverUrl.get().toString(), "login.html")
        val form = client.get(loginPage) { expectSuccess = false }
        val csrfToken = csrfToken(form.bodyAsText())
        val formSession = sessionCookie(form)
        val response = client.submitForm(
            url = loginPage,
            formParameters = parameters {
                append("user", username)
                append("pass", password)
                csrfToken?.let { append(CSRF_FIELD, it) }
            },
        ) {
            expectSuccess = false
            formSession?.let { header(HttpHeaders.Cookie, SESSION_COOKIE + it) }
        }
        if (response.status.value >= 400) throw ResponseException(response, "")
        if (response.status.isSuccess()) throw SimpleLoginRejected()
        return sessionCookie(response) ?: throw SimpleLoginRejected()
    }
}

internal fun sessionCookie(response: HttpResponse): String? =
    response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        .map { it.substringBefore(';').trim() }
        .firstOrNull { it.startsWith(SESSION_COOKIE) }
        ?.removePrefix(SESSION_COOKIE)
        ?.takeIf { it.isNotEmpty() }

internal fun csrfToken(loginPage: String): String? =
    CSRF_INPUT.find(loginPage)?.value
        ?.let { CSRF_VALUE.find(it) }
        ?.groupValues?.get(1)
        ?.takeIf { it.isNotEmpty() }

private const val SESSION_COOKIE = "JSESSIONID="
private const val CSRF_FIELD = "csrf-token"
private val CSRF_INPUT = Regex("""<input[^>]*\bname="$CSRF_FIELD"[^>]*>""")
private val CSRF_VALUE = Regex("""\bvalue="([^"]*)"""")

class SimpleLoginRejected : IllegalStateException("Unauthorized: the server did not accept the username or password")
