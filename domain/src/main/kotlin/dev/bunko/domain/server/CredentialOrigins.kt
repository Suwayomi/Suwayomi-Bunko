/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import dev.bunko.domain.server.model.parseServerUrl
import io.ktor.http.Url

// the scheme://host:port pairs that stored credentials are sent to
data class CredentialOrigins(
    val primary: String?,
    val fallback: String?,
)

fun credentialOrigins(
    server: String,
    port: Int,
    fallback: String,
): CredentialOrigins {
    val primary = parseServerUrl(server, port, "")
    val backup = parseFallbackOrigin(fallback, primary?.protocol?.name ?: "http", primary?.port ?: port)
    return CredentialOrigins(
        primary = primary?.let { "${it.protocol.name}://${it.host}:${it.port}" },
        fallback = backup?.toString(),
    )
}

// only a move from one real origin to another counts; clearing an address sends nothing anywhere
fun CredentialOrigins.movedFrom(old: CredentialOrigins): Boolean =
    moved(old.primary, primary) || moved(old.fallback, fallback)

private fun moved(
    old: String?,
    new: String?,
): Boolean = old != null && new != null && old != new

fun credentialOrigins(
    serverUrl: Url,
    fallback: String,
): CredentialOrigins =
    CredentialOrigins(
        primary = "${serverUrl.protocol.name}://${serverUrl.host}:${serverUrl.port}",
        fallback = parseFallbackOrigin(fallback, serverUrl.protocol.name, serverUrl.port)?.toString(),
    )

fun CredentialOrigins.trusts(url: Url): Boolean {
    val origin = "${url.protocol.name}://${url.host}:${url.port}"
    return origin.equals(primary, ignoreCase = true) || origin.equals(fallback, ignoreCase = true)
}
