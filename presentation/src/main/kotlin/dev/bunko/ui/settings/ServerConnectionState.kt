/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import androidx.compose.runtime.Stable
import dev.bunko.domain.server.ConnectionError
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.model.Proxy
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.ImmutableMap

sealed interface ConnectionStatus {
    data object Checking : ConnectionStatus

    data object InvalidAddress : ConnectionStatus

    data class Connected(
        val serverVersion: String,
    ) : ConnectionStatus

    data class SignInRequired(
        val error: ConnectionError,
    ) : ConnectionStatus

    data class Failed(
        val error: ConnectionError,
    ) : ConnectionStatus
}

sealed interface SignInState {
    data object Idle : SignInState

    data object InProgress : SignInState

    data class Failed(
        val error: ConnectionError,
    ) : SignInState
}

sealed interface ServerSettingsState {
    data object Loading : ServerSettingsState

    data object Unavailable : ServerSettingsState

    data class Loaded(
        val settings: ServerSettings,
    ) : ServerSettingsState
}

@Stable
data class ServerScreenState(
    val address: ServerAddress,
    val connection: ConnectionStatus,
    val hasSession: Boolean,
    val signIn: SignInState,
    val settings: ServerSettingsState,
)

data class ServerPreferenceRows(
    val auth: PreferenceMutableStateFlow<Auth>,
    val authChoices: ImmutableMap<Auth, StringResource>,
    val username: PreferenceMutableStateFlow<String>,
    val password: PreferenceMutableStateFlow<String>,
    val proxy: PreferenceMutableStateFlow<Proxy>,
    val proxyChoices: ImmutableMap<Proxy, StringResource>,
    val httpHost: PreferenceMutableStateFlow<String>,
    val httpPort: PreferenceMutableStateFlow<String>,
    val socksHost: PreferenceMutableStateFlow<String>,
    val socksPort: PreferenceMutableStateFlow<String>,
)

interface ServerSettingsActions {
    fun saveAddress(address: ServerAddress)

    fun checkConnection()

    fun onSignIn(
        username: String,
        password: String,
    )

    fun onSignOut()
}
