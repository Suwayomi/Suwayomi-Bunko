/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import io.ktor.http.Url
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerOriginTest {
    private fun parse(text: String) = parseFallbackOrigin(text, "http", 4567)?.toString()

    @Test
    fun `fallback origins inherit the primary's port only when nothing says otherwise`() {
        assertEquals("http://backup.lan:4567", parse("backup.lan"))
        assertEquals("http://backup.lan:8080", parse("backup.lan:8080/"))
        assertEquals("https://example.org:443", parse("https://example.org/path"))
        assertEquals("http://backup.lan:4567", parse("http://backup.lan"))
        assertEquals("http://[::1]:4567", parse("[::1]"))
        assertEquals("http://[::1]:8080", parse("http://[::1]:8080"))
        assertEquals("http://user.lan:4567", parse("me@user.lan"))
    }

    @Test
    fun `hosts are lower case ASCII, as OkHttp makes them`() {
        assertEquals("http://backup.lan:4567", parse("Backup.LAN"))
        assertEquals("http://xn--bcher-kva.example:4567", parse("bücher.example"))
    }

    @Test
    fun `what isn't an http address with a host is no fallback`() {
        assertNull(parse("  "))
        assertNull(parse("ftp://x"))
        assertNull(parse("back up"))
        assertNull(parse("http://"))
        assertNull(parse("backup.lan:"))
    }

    @Test
    fun `credentials go to the fallback the client switches to`() {
        val origins = credentialOrigins(Url("http://home.lan:4567/prefix"), "[::1]:8080")
        assertTrue(origins.trusts(Url("http://[::1]:8080/api/graphql")))
        assertTrue(origins.trusts(Url("http://HOME.lan:4567/x")))
        assertFalse(origins.trusts(Url("http://[::1]:4567/api/graphql")))
    }
}
