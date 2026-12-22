/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import java.io.IOException
import java.net.IDN

data class ServerOrigin(
    val scheme: String,
    val host: String,
    val port: Int,
) {
    override fun toString() = "$scheme://$host:$port"
}

fun parseFallbackOrigin(
    text: String,
    primaryScheme: String,
    primaryPort: Int,
): ServerOrigin? {
    val trimmed = text.trim().trimEnd('/').ifEmpty { return null }
    val typedScheme = "://" in trimmed
    val origin = parseOrigin(if (typedScheme) trimmed else "$primaryScheme://$trimmed") ?: return null
    val inheritPort = !hasExplicitPort(trimmed) && (!typedScheme || origin.scheme == primaryScheme)
    return if (inheritPort && primaryPort in 1..65535) origin.copy(port = primaryPort) else origin
}

private fun parseOrigin(address: String): ServerOrigin? {
    if (authority(address).endsWith(':')) return null
    val url = runCatching { URLBuilder(address).build() }.getOrNull() ?: return null
    if (url.protocol != URLProtocol.HTTP && url.protocol != URLProtocol.HTTPS) return null
    val host = canonicalHost(url.host) ?: return null
    return ServerOrigin(url.protocol.name, host, url.port)
}

private fun canonicalHost(host: String): String? {
    if (host.startsWith('[')) return host.lowercase().takeIf { it.endsWith(']') && it.length > 2 && it.drop(1).dropLast(1).all { c -> c.isLetterOrDigit() || c == ':' || c == '.' } }
    if (host.isBlank()) return null
    val ascii = runCatching { IDN.toASCII(host, IDN.ALLOW_UNASSIGNED) }.getOrNull()?.lowercase() ?: return null
    return ascii.takeIf { it.isNotEmpty() && it.none { c -> c <= ' ' || c.code >= 0x7f || c in FORBIDDEN_HOST_CHARS } }
}

private const val FORBIDDEN_HOST_CHARS = "#%/:?@[\\]"

private fun authority(address: String) = address.substringAfter("://").substringBefore('/').substringAfterLast('@')

internal fun hasExplicitPort(address: String): Boolean {
    val authority = authority(address)
    return if (authority.startsWith('[')) authority.substringAfter(']').startsWith(':') else ':' in authority
}

class FailoverException(
    primary: IOException,
    fallback: IOException,
) : IOException(listOfNotNull(primary.message, fallback.message).joinToString("\n"), fallback)
