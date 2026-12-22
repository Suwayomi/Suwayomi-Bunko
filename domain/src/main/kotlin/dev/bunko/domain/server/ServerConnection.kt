/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.server.service.ServerPreferences
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

typealias Http = StateFlow<HttpClient>

typealias HttpNoAuth = StateFlow<HttpClient>

typealias ExternalHttp = StateFlow<HttpClient>

typealias ServerConnection = StateFlow<HttpConfig>

data class ProxySettings(
    val kind: Proxy,
    val httpHost: String,
    val httpPort: Int,
    val socksHost: String,
    val socksPort: Int,
)

data class HttpConfig(
    val serverUrl: Url,
    val fallbackServer: String,
    val proxy: ProxySettings,
)

fun ServerPreferences.httpConfig(): HttpConfig =
    HttpConfig(
        serverUrl = serverUrl().get(),
        fallbackServer = fallbackServer().get(),
        proxy = ProxySettings(proxy().get(), proxyHttpHost().get(), proxyHttpPort().get(), proxySocksHost().get(), proxySocksPort().get()),
    )

fun serverConnection(
    scope: CoroutineScope,
    preferences: ServerPreferences,
): ServerConnection {
    val read = with(preferences) {
        listOf(serverUrl(), fallbackServer(), proxy(), proxyHttpHost(), proxyHttpPort(), proxySocksHost(), proxySocksPort())
    }
    return read.map { it.values() }.merge()
        .map { preferences.httpConfig() }
        .stateIn(scope, SharingStarted.Eagerly, preferences.httpConfig())
}
