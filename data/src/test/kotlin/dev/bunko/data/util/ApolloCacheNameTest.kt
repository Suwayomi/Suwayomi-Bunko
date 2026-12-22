/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import dev.bunko.domain.server.CredentialOrigins
import dev.bunko.domain.server.model.Auth
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ApolloCacheNameTest {
    private val origins = CredentialOrigins("http://home.lan:4567", "https://example.org:443")

    @Test
    fun `the name is stable`() {
        val name = cacheFileName(origins, Auth.UI, "sora")
        assertTrue(name.matches(Regex("apollo_[0-9a-f]{32}\\.db")), name)
        assertEquals(name, cacheFileName(origins.copy(), Auth.UI, "sora"))
        assertEquals("apollo_f2e38201aed1f9afc83059e87f25f3f4.db", name)
    }

    @Test
    fun `every part of the identity changes the name`() {
        val name = cacheFileName(origins, Auth.UI, "sora")
        assertNotEquals(name, cacheFileName(origins, Auth.UI, "other"))
        assertNotEquals(name, cacheFileName(origins, Auth.SIMPLE, "sora"))
        assertNotEquals(name, cacheFileName(origins.copy(fallback = null), Auth.UI, "sora"))
        assertNotEquals(name, cacheFileName(origins.copy(primary = "http://home.lan:4568"), Auth.UI, "sora"))
    }

    @Test
    fun `parts can't run into each other`() {
        assertNotEquals(
            cacheFileName(CredentialOrigins("ab", "c"), Auth.NONE, ""),
            cacheFileName(CredentialOrigins("a", "bc"), Auth.NONE, ""),
        )
    }
}
