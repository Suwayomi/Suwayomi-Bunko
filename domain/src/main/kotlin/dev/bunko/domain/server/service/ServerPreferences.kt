/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server.service

import dev.bunko.core.axiom.SUWAYOMI_PORT
import dev.bunko.core.prefs.EncryptedPreference
import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.PreferenceStore
import dev.bunko.core.prefs.SecretCipher
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.server.model.ServerUrlPreference
import io.ktor.http.Url

class ServerPreferences(
    private val preferenceStore: PreferenceStore,
    cipher: SecretCipher = SecretCipher.Keystore,
) {
    private val authPassword = EncryptedPreference(preferenceStore.getString("auth_password"), cipher)

    fun server(): Preference<String> = preferenceStore.getString("server_url", "http://localhost")

    fun port(): Preference<Int> = preferenceStore.getInt("server_port", SUWAYOMI_PORT)

    fun pathPrefix(): Preference<String> = preferenceStore.getString("server_path_prefix", "")

    fun serverUrl(): Preference<Url> = ServerUrlPreference("", server(), port(), pathPrefix())

    fun fallbackServer(): Preference<String> = preferenceStore.getString("server_fallback_url", "")

    fun proxy(): Preference<Proxy> = preferenceStore.getEnum("proxy", Proxy.NO_PROXY, Proxy.serializer())

    fun proxyHttpHost(): Preference<String> = preferenceStore.getString("proxy_http_host")

    fun proxyHttpPort(): Preference<Int> = preferenceStore.getInt("proxy_http_port")

    fun proxySocksHost(): Preference<String> = preferenceStore.getString("proxy_socks_host")

    fun proxySocksPort(): Preference<Int> = preferenceStore.getInt("proxy_socks_port")

    fun auth(): Preference<Auth> = preferenceStore.getEnum("auth", Auth.NONE, Auth.serializer())

    fun authUsername(): Preference<String> = preferenceStore.getString("auth_username")

    fun authPassword(): Preference<String> = authPassword
}
