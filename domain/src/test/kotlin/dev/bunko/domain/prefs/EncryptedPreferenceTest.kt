/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.prefs

import dev.bunko.core.prefs.AesGcmCipher
import dev.bunko.core.prefs.EncryptedPreference
import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.core.prefs.SecretCipher
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

internal fun testKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

internal fun testCipher(): SecretCipher = AesGcmCipher(::testKey)

@RunWith(RobolectricTestRunner::class)
class EncryptedPreferenceTest {
    private lateinit var factory: PreferenceStoreFactory

    @Before
    fun setUp() {
        factory = PreferenceStoreFactory(RuntimeEnvironment.getApplication())
    }

    private val raw get() = factory.create("user").getString("ui_access_token")

    @Test
    fun `a value is stored encrypted and read back`() {
        val cipher = testCipher()
        val pref = EncryptedPreference(raw, cipher)
        pref.set("token-123")
        assertNotEquals("token-123", raw.get())
        assertEquals("token-123", pref.get())
        assertEquals("token-123", EncryptedPreference(raw, cipher).get())
    }

    @Test
    fun `the key is looked up once, and again after a failed lookup`() {
        var lookups = 0
        val key = testKey()
        val cipher = AesGcmCipher {
            lookups++
            if (lookups == 1) error("keystore busy") else key
        }
        assertFailsWith<IllegalStateException> { cipher.encrypt("a") }
        val stored = List(5) { cipher.encrypt("secret $it") }
        stored.forEachIndexed { i, it -> assertEquals("secret $i", cipher.decrypt(it)) }
        assertEquals(2, lookups)
    }

    @Test
    fun `plain text never passes for an encrypted value`() {
        val cipher = testCipher()
        listOf("hunter2", "dGhpcyBpcyBhIHBsYWluIGJhc2U2NCB0b2tlbiB2YWx1ZQ==", "eyJhbGciOiJIUzI1NiJ9.e30.abc").forEach {
            assertFailsWith<Exception> { cipher.decrypt(it) }
        }
    }

    @Test
    fun `a value that can't be decrypted is deleted and reads as unset`() {
        raw.set("plain-token")
        val pref = EncryptedPreference(raw, testCipher())
        assertEquals("", pref.get())
        assertFalse(raw.isSet())
    }

    @Test
    fun `the last decryption is reused until the stored value changes`() {
        val inner = testCipher()
        var decryptions = 0
        val counting = object : SecretCipher by inner {
            override fun decrypt(stored: String): String = inner.decrypt(stored).also { decryptions++ }
        }
        val pref = EncryptedPreference(raw, counting)
        pref.set("one")
        repeat(3) { assertEquals("one", pref.get()) }
        assertEquals(1, decryptions)
        pref.set("two")
        repeat(3) { assertEquals("two", pref.get()) }
        assertEquals(2, decryptions)
    }
}
