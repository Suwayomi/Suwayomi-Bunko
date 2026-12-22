/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.prefs

import android.security.keystore.KeyPermanentlyInvalidatedException
import javax.crypto.AEADBadTagException
import com.diamondedge.logging.logging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class EncryptedPreference(
    private val raw: Preference<String>,
    private val cipher: SecretCipher = SecretCipher.Keystore,
) : Preference<String> {
    @Volatile
    private var last: Pair<String, String>? = null

    override fun key() = raw.key()

    override fun get(): String = decrypt(raw.get())

    override fun set(value: String) = raw.set(cipher.encrypt(value))

    override fun isSet() = raw.isSet()

    override fun delete() = raw.delete()

    override fun defaultValue() = ""

    override fun changes(): Flow<String> = raw.changes().map(::decrypt)

    override fun values(): Flow<String> = raw.values().map(::decrypt)

    override fun stateIn(scope: CoroutineScope): StateFlow<String> = values().stateIn(scope, SharingStarted.Eagerly, get())

    private fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        last?.let { (cipherText, plain) -> if (cipherText == stored) return plain }
        return try {
            cipher.decrypt(stored).also { last = stored to it }
        } catch (e: Exception) {
            if (e is AEADBadTagException || e is KeyPermanentlyInvalidatedException || e is IllegalArgumentException) {
                log.warn(e) { "Can't decrypt ${key()}, deleting it" }
                raw.delete()
            } else {
                log.warn(e) { "Can't decrypt ${key()} for now, keeping it" }
            }
            ""
        }
    }

    private companion object {
        val log = logging()
    }
}
