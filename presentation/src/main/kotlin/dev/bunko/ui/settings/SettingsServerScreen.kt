/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.uicore.resources.rememberLabels
import dev.icerock.moko.resources.StringResource
import dev.bunko.ui.base.screenEdges
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.bunko.core.lang.launchIO
import dev.bunko.domain.server.interactor.DetectServerPort
import dev.bunko.domain.server.ConnectionError
import dev.bunko.domain.server.credentialOrigins
import dev.bunko.domain.server.isNetwork
import dev.bunko.domain.server.movedFrom
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.server.model.parseServerUrl
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.server.toConnectionError
import dev.bunko.domain.settings.interactor.AboutServer
import dev.bunko.domain.settings.interactor.GetSettings
import dev.bunko.domain.settings.interactor.SetSettings
import dev.bunko.domain.user.interactor.UserLoginSimple
import dev.bunko.domain.user.interactor.UserLoginUI
import dev.bunko.domain.user.interactor.UserLogout
import dev.bunko.domain.user.service.UserPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.message
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.EditTextPreference
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.PreferenceRowsSkeleton
import dev.bunko.uicore.components.bottomBars
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.VerticalScrollbar
import dev.bunko.uicore.components.rememberScrollbarAdapter
import dev.bunko.uicore.prefs.asStateIn
import dev.bunko.uicore.prefs.asStringStateIn
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Length
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import dev.bunko.core.lang.stateFrom
import dev.bunko.ui.base.screen.BaseScreen
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import kotlin.time.Duration.Companion.milliseconds

class SettingsServerScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsServerViewModel() }
        SettingsServerScreenContent(
            state = vm.state.collectAsStateWithLifecycle().value,
            rows = vm.rows,
            actions = vm,
        )
    }
}

@OptIn(FlowPreview::class)
@Inject
class SettingsServerViewModel(
    private val aboutServer: AboutServer,
    private val detectServerPort: DetectServerPort,
    private val getSettings: GetSettings,
    private val setSettings: SetSettings,
    serverPreferences: ServerPreferences,
    userPreferences: UserPreferences,
    private val userLoginSimple: UserLoginSimple,
    private val userLoginUi: UserLoginUI,
    private val userLogout: UserLogout,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper),
    ServerSettingsActions {
    private val serverUrl = serverPreferences.server().asStateIn(scope)
    private val serverPort = serverPreferences.port().asStringStateIn(scope)
    private val serverPathPrefix = serverPreferences.pathPrefix().asStateIn(scope)
    private val serverFallback = serverPreferences.fallbackServer().asStateIn(scope)

    private val serverAddress = combine(serverUrl, serverPort, serverPathPrefix, serverFallback) { url, port, prefix, fallback ->
        ServerAddress(url, port.toPortField(), prefix, fallback)
    }
        .stateIn(scope, SharingStarted.Eagerly, currentAddress())

    private val proxy = serverPreferences.proxy().asStateIn(scope)
    private val httpHost = serverPreferences.proxyHttpHost().asStateIn(scope)
    private val httpPort = serverPreferences.proxyHttpPort().asStringStateIn(scope)
    private val socksHost = serverPreferences.proxySocksHost().asStateIn(scope)
    private val socksPort = serverPreferences.proxySocksPort().asStringStateIn(scope)

    private val auth = serverPreferences.auth().asStateIn(scope)
    private val authUsername = serverPreferences.authUsername().asStateIn(scope)
    private val authPassword = serverPreferences.authPassword().asStateIn(scope)

    private val hasSession = combine(auth, userPreferences.uiRefreshToken().asStateIn(scope), userPreferences.simpleSession().asStateIn(scope)) {
        auth,
        refreshToken,
        session,
        ->
        when (auth) {
            Auth.UI -> refreshToken.isNotBlank()
            Auth.SIMPLE -> session.isNotBlank()
            else -> false
        }
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private val _connection = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Checking)
    private val connection = _connection.asStateFlow()

    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    private val signIn = _signIn.asStateFlow()

    private val _serverSettings = MutableStateFlow<ServerSettingsState>(ServerSettingsState.Loading)
    private val serverSettings = _serverSettings.asStateFlow()

    private val recheck = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var checkJob: Job? = null
    private var settingsScope: CoroutineScope? = null

    private val proxyChoices: ImmutableMap<Proxy, StringResource> =
        persistentMapOf(
            Proxy.NO_PROXY to MR.strings.no_proxy,
            Proxy.HTTP_PROXY to MR.strings.http_proxy,
            Proxy.SOCKS_PROXY to MR.strings.socks_proxy,
        )

    private val authChoices: ImmutableMap<Auth, StringResource> =
        persistentMapOf(
            Auth.NONE to MR.strings.no_auth,
            Auth.BASIC to MR.strings.basic_auth,
            Auth.SIMPLE to MR.strings.simple_auth,
            Auth.UI to MR.strings.ui_login,
        )

    val rows = ServerPreferenceRows(
        auth = auth,
        authChoices = authChoices,
        username = authUsername,
        password = authPassword,
        proxy = proxy,
        proxyChoices = proxyChoices,
        httpHost = httpHost,
        httpPort = httpPort,
        socksHost = socksHost,
        socksPort = socksPort,
    )

    val state = scope.stateFrom(serverAddress, connection, hasSession, signIn, serverSettings) {
        ServerScreenState(serverAddress.value, connection.value, hasSession.value, signIn.value, serverSettings.value)
    }

    override fun saveAddress(address: ServerAddress) {
        val typedPort = address.portNumber ?: return
        val url = address.url.trim()
        val pathPrefix = address.pathPrefix.trim()
        val fallback = address.fallback.trim()
        scope.launch {
            val port = if (typedPort == 0) {
                _connection.value = ConnectionStatus.Checking
                detectServerPort.await(url, pathPrefix) ?: 0
            } else {
                typedPort
            }
            val before = credentialOrigins(serverUrl.value, serverPort.value.toIntOrNull() ?: 0, serverFallback.value)
            val moved = credentialOrigins(url, port, fallback).movedFrom(before)
            // clear before saving, so no request ever pairs the new host with the old credentials
            if (moved) signOutForAddressChange()
            serverUrl.value = url
            serverPort.value = port.toString()
            serverPathPrefix.value = pathPrefix
            serverFallback.value = fallback
            requestCheck()
        }
    }

    private fun missingCredentials() =
        auth.value in SIGN_IN_AUTH && !hasSession.value && authPassword.value.isEmpty()

    private suspend fun signOutForAddressChange() {
        val wasSignedIn = hasSession.value || authPassword.value.isNotEmpty()
        userLogout.await()
        authPassword.value = ""
        _signIn.value = SignInState.Idle
        if (wasSignedIn) toast(MR.strings.signed_out_server_changed.toPlatformString(), Length.LONG)
    }

    override fun onSignIn(
        username: String,
        password: String,
    ) {
        if (_signIn.value is SignInState.InProgress) return
        authUsername.value = username
        authPassword.value = password
        when (auth.value) {
            Auth.SIMPLE, Auth.UI -> login(auth.value, username, password)
            Auth.NONE, Auth.BASIC -> requestCheck()
        }
    }

    override fun onSignOut() {
        scope.launch {
            userLogout.await()
            _signIn.value = SignInState.Idle
            checkConnection()
        }
    }

    override fun checkConnection() {
        checkJob?.cancel()
        if (parseServerUrl(serverUrl.value, serverPort.value.toIntOrNull() ?: 0, serverPathPrefix.value) == null) {
            _connection.value = ConnectionStatus.InvalidAddress
            replaceServerSettings(ServerSettingsState.Unavailable)
            return
        }
        _connection.value = ConnectionStatus.Checking
        replaceServerSettings(ServerSettingsState.Loading)
        checkJob = scope.launchIO {
            val loaded = aboutServer.await().mapCatching { about -> about to getSettings.await().getOrThrow() }
            ensureActive()
            loaded.onSuccess { (about, settings) ->
                replaceServerSettings {
                    ServerSettingsState.Loaded(ServerSettings(setSettings, it, settings, ::onSettingSaveFailed))
                }
                _connection.value = ConnectionStatus.Connected(about.version)
            }.onFailure { error ->
                val cause = error.toConnectionError()
                _connection.value = if (cause is ConnectionError.Unauthorized || (!cause.isNetwork && missingCredentials())) {
                    ConnectionStatus.SignInRequired(cause)
                } else {
                    ConnectionStatus.Failed(cause)
                }
                replaceServerSettings(ServerSettingsState.Unavailable)
            }
        }
    }

    private fun requestCheck() {
        _connection.value = ConnectionStatus.Checking
        recheck.tryEmit(Unit)
    }

    private fun login(
        mode: Auth,
        username: String,
        password: String,
    ) {
        _signIn.value = SignInState.InProgress
        scope.launch {
            val result = if (mode == Auth.SIMPLE) {
                userLoginSimple.await(username, password).map { }
            } else {
                userLoginUi.await(username, password).map { }
            }
            result.onSuccess {
                _signIn.value = SignInState.Idle
                checkConnection()
            }.onFailure { error ->
                val cause = error.toConnectionError()
                val shown = if (cause.isNetwork ||
                    cause is ConnectionError.NotSuwayomi
                ) {
                    cause
                } else {
                    ConnectionError.Unauthorized(cause.detail)
                }
                _signIn.value = SignInState.Failed(shown)
            }
        }
    }

    private fun onSettingSaveFailed(error: Throwable) {
        val reason = error.toConnectionError().message.toPlatformString()
        toast(MR.strings.server_setting_save_failed.toPlatformString(reason), Length.LONG)
    }

    private fun replaceServerSettings(state: ServerSettingsState) = replaceServerSettings { state }

    private fun replaceServerSettings(create: (CoroutineScope) -> ServerSettingsState) {
        settingsScope?.cancel()
        val child = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        settingsScope = child
        _serverSettings.value = create(child)
    }

    private fun currentAddress() = ServerAddress(serverUrl.value, serverPort.value.toPortField(), serverPathPrefix.value, serverFallback.value)

    private fun String.toPortField() = takeUnless { it == "0" }.orEmpty()

    init {
        val connectionPrefs = listOf<Flow<Any>>(
            serverUrl,
            serverPort,
            serverPathPrefix,
            serverFallback,
            proxy,
            httpHost,
            httpPort,
            socksHost,
            socksPort,
            auth,
            authUsername,
            authPassword,
        )
        merge(combine(connectionPrefs) { it.toList() }.drop(1).map { }, recheck)
            .onEach { _connection.value = ConnectionStatus.Checking }
            .debounce(CLIENT_REBUILD_SETTLE)
            .onEach { checkConnection() }
            .launchIn(scope)
        auth.drop(1).onEach { _signIn.value = SignInState.Idle }.launchIn(scope)
        checkConnection()
    }

    private companion object {
        val CLIENT_REBUILD_SETTLE = 400.milliseconds
        val SIGN_IN_AUTH = setOf(Auth.UI, Auth.SIMPLE)
    }
}

@Composable
fun SettingsServerScreenContent(
    state: ServerScreenState,
    rows: ServerPreferenceRows,
    actions: ServerSettingsActions,
) {
    val connection = state.connection
    val authValue by rows.auth.collectAsStateWithLifecycle()
    val proxyValue by rows.proxy.collectAsStateWithLifecycle()
    val username by rows.username.collectAsStateWithLifecycle()
    val password by rows.password.collectAsStateWithLifecycle()
    val proxyChoices = rememberLabels(rows.proxyChoices)
    val authChoices = rememberLabels(rows.authChoices)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.windowInsetsPadding(
            WindowInsets.screenEdges,
        ),
        topBar = {
            Toolbar(stringResource(MR.strings.settings_server_screen))
        },
    ) {
        Box(Modifier.padding(it)) {
            val listState = rememberLazyListState()
            val bottomInsets = WindowInsets.bottomBars
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = bottomInsets.asPaddingValues(),
            ) {
                item { PreferenceSectionHeader(stringResource(MR.strings.settings_section_connection)) }
                item { ConnectionStatusCard(connection, onRetry = actions::checkConnection) }
                item {
                    ServerAddressForm(
                        saved = state.address,
                        checking = connection is ConnectionStatus.Checking,
                        onSave = actions::saveAddress,
                        onTest = actions::checkConnection,
                    )
                }

                item { PreferenceSectionHeader(stringResource(MR.strings.authentication)) }
                item { ChoicePreference(rows.auth, authChoices, stringResource(MR.strings.auth_method)) }
                if (authValue != Auth.NONE) {
                    item {
                        AuthForm(
                            auth = authValue,
                            savedUsername = username,
                            savedPassword = password,
                            hasSession = state.hasSession,
                            status = connection,
                            signIn = state.signIn,
                            onSignIn = actions::onSignIn,
                            onSignOut = actions::onSignOut,
                        )
                    }
                }

                item { PreferenceSectionHeader(stringResource(MR.strings.settings_section_proxy)) }
                item { ChoicePreference(rows.proxy, proxyChoices, stringResource(MR.strings.server_proxy)) }
                proxyItems(rows, proxyValue)

                item { PreferenceSectionHeader(stringResource(MR.strings.host_settings)) }
                when (val settings = state.settings) {
                    is ServerSettingsState.Loaded -> ServerSettingsItems(settings.settings)

                    ServerSettingsState.Unavailable -> item {
                        PreferenceRow(
                            stringResource(MR.strings.server_settings_unavailable),
                            subtitle = stringResource(MR.strings.server_settings_unavailable_sub),
                            enabled = false,
                        )
                    }

                    ServerSettingsState.Loading -> item { PreferenceRowsSkeleton(rows = 6) }
                }
            }
            VerticalScrollbar(
                rememberScrollbarAdapter(listState),
                Modifier.align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .windowInsetsPadding(bottomInsets),
            )
        }
    }
}

private fun LazyListScope.proxyItems(
    rows: ServerPreferenceRows,
    proxy: Proxy,
) {
    when (proxy) {
        Proxy.NO_PROXY -> {
            Unit
        }

        Proxy.HTTP_PROXY -> {
            item { EditTextPreference(rows.httpHost, stringResource(MR.strings.http_proxy), rows.httpHost.collectAsStateWithLifecycle().value) }
            item { EditTextPreference(rows.httpPort, stringResource(MR.strings.http_port), rows.httpPort.collectAsStateWithLifecycle().value) }
        }

        Proxy.SOCKS_PROXY -> {
            item { EditTextPreference(rows.socksHost, stringResource(MR.strings.socks_proxy), rows.socksHost.collectAsStateWithLifecycle().value) }
            item { EditTextPreference(rows.socksPort, stringResource(MR.strings.socks_port), rows.socksPort.collectAsStateWithLifecycle().value) }
        }
    }
}
