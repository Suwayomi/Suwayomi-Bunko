package dev.bunko.domain.user.service

import dev.bunko.core.prefs.EncryptedPreference
import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.PreferenceStore
import dev.bunko.core.prefs.SecretCipher

class UserPreferences(
    private val preferenceStore: PreferenceStore,
    cipher: SecretCipher = SecretCipher.Keystore,
) {
    private val uiRefreshToken = EncryptedPreference(preferenceStore.getString("ui_refresh_token", ""), cipher)
    private val uiAccessToken = EncryptedPreference(preferenceStore.getString("ui_access_token", ""), cipher)
    private val simpleSession = EncryptedPreference(preferenceStore.getString("simple_session", ""), cipher)
    private val simplePassword = EncryptedPreference(preferenceStore.getString("simple_password", ""), cipher)

    fun uiRefreshToken(): Preference<String> = uiRefreshToken

    fun uiAccessToken(): Preference<String> = uiAccessToken

    fun simpleSession(): Preference<String> = simpleSession

    fun simpleUsername(): Preference<String> = preferenceStore.getString("simple_username", "")

    fun simplePassword(): Preference<String> = simplePassword
}
