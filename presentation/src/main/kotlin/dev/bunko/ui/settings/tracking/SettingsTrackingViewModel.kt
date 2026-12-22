/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings.tracking

import dev.bunko.domain.discord.DiscordPresence
import kotlinx.collections.immutable.ImmutableMap
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.core.lang.stateFrom
import androidx.compose.runtime.Stable
import dev.bunko.domain.discord.TokenCheck
import dev.bunko.domain.discord.model.DiscordStatus
import dev.bunko.domain.discord.service.DiscordPreferences
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.track.interactor.Tracking
import dev.bunko.domain.track.model.Tracker
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.toLoadState
import dev.bunko.ui.base.userMessage
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import dev.bunko.ui.base.res

sealed interface DiscordLink {
    data object Idle : DiscordLink

    data object Checking : DiscordLink

    data class Failed(val message: StringResource) : DiscordLink
}

@Stable
data class TrackingState(
    val trackers: LoadState<ImmutableList<Tracker>>,
    val credentialsFor: Tracker?,
    val discordUsername: String,
    val discordLink: DiscordLink,
    val incognito: Boolean,
)

data class DiscordPreferenceRows(
    val enabled: PreferenceMutableStateFlow<Boolean>,
    val status: PreferenceMutableStateFlow<DiscordStatus>,
    val statusChoices: ImmutableMap<DiscordStatus, StringResource>,
    val showChapter: PreferenceMutableStateFlow<Boolean>,
    val showTimestamp: PreferenceMutableStateFlow<Boolean>,
    val showCover: PreferenceMutableStateFlow<Boolean>,
)

interface TrackingActions {
    fun loadTrackers()

    fun login(tracker: Tracker): String?

    fun dismissCredentials()

    fun loginCredentials(
        tracker: Tracker,
        username: String,
        password: String,
    )

    fun logout(tracker: Tracker)

    fun linkDiscord(token: String)

    fun resetDiscordLink()

    fun unlinkDiscord()
}

@Inject
class SettingsTrackingViewModel(
    private val tracking: Tracking,
    private val trackerOAuth: TrackerOAuth,
    private val discordPresence: DiscordPresence,
    private val discordPreferences: DiscordPreferences,
    serverPreferences: ServerPreferences,
    uiPreferences: UiPreferences,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper),
    TrackingActions {
    val serverUrl: String = serverPreferences.serverUrl().get().toString()

    private val _trackers = MutableStateFlow<LoadState<ImmutableList<Tracker>>>(LoadState.Loading)
    private val trackers = _trackers.asStateFlow()

    private val _credentialsFor = MutableStateFlow<Tracker?>(null)
    private val credentialsFor = _credentialsFor.asStateFlow()

    val discord = DiscordPreferenceRows(
        enabled = discordPreferences.enabled().asStateFlow(),
        status = discordPreferences.status().asStateFlow(),
        statusChoices = DiscordStatus.entries.associateWith { it.res }.toImmutableMap(),
        showChapter = discordPreferences.showChapter().asStateFlow(),
        showTimestamp = discordPreferences.showTimestamp().asStateFlow(),
        showCover = discordPreferences.showCover().asStateFlow(),
    )
    private val discordUsername = discordPreferences.username().asStateFlow()
    private val incognito = uiPreferences.incognito().asStateFlow()

    private val _discordLink = MutableStateFlow<DiscordLink>(DiscordLink.Idle)
    private val discordLink = _discordLink.asStateFlow()

    val state = scope.stateFrom(trackers, credentialsFor, discordUsername, discordLink, incognito) {
        TrackingState(trackers.value, credentialsFor.value, discordUsername.value, discordLink.value, incognito.value)
    }

    init {
        loadTrackers()
        trackerOAuth.results
            .onEach { result ->
                when (result) {
                    is OAuthResult.LoggedIn -> toast(MR.strings.tracker_login_success.toPlatformString(result.trackerName))
                    is OAuthResult.Expired -> toast(MR.strings.tracker_login_expired.toPlatformString(result.trackerName))
                    is OAuthResult.Failed -> toast(
                        result.cause?.userMessage?.toPlatformString()
                            ?: MR.strings.tracker_login_failed.toPlatformString(result.trackerName),
                    )
                }
                trackerOAuth.consumed()
                loadTrackers()
            }
            .launchIn(scope)
    }

    override fun loadTrackers() {
        scope.launch {
            if (_trackers.value !is LoadState.Loaded) _trackers.value = LoadState.Loading
            _trackers.value = tracking.trackers().map { it.toImmutableList() }.toLoadState()
        }
    }

    override fun login(tracker: Tracker): String? {
        val url = trackerOAuth.begin(tracker)
        if (url == null) _credentialsFor.value = tracker
        return url
    }

    override fun dismissCredentials() {
        _credentialsFor.value = null
    }

    override fun loginCredentials(tracker: Tracker, username: String, password: String) {
        _credentialsFor.value = null
        scope.launch {
            tracking.loginCredentials(tracker.id, username.trim(), password)
                .onSuccess { loggedIn ->
                    toast(
                        if (loggedIn) {
                            MR.strings.tracker_login_success.toPlatformString(tracker.name)
                        } else {
                            MR.strings.tracker_login_failed.toPlatformString(tracker.name)
                        },
                    )
                }
                .onFailure { toastFailure(it) }
            loadTrackers()
        }
    }

    override fun logout(tracker: Tracker) {
        scope.launch {
            tracking.logout(tracker.id).onFailure { toastFailure(it) }
            loadTrackers()
        }
    }

    override fun linkDiscord(token: String) {
        if (token.isBlank()) return
        _discordLink.value = DiscordLink.Checking
        scope.launch {
            when (val check = discordPresence.checkToken(token)) {
                is TokenCheck.Valid -> {
                    discordPreferences.token().set(token.trim())
                    discordPreferences.username().set(check.username)
                    _discordLink.value = DiscordLink.Idle
                }

                TokenCheck.Invalid -> _discordLink.value = DiscordLink.Failed(MR.strings.discord_token_invalid)

                is TokenCheck.Failed -> _discordLink.value = DiscordLink.Failed(check.cause.userMessage)
            }
        }
    }

    override fun resetDiscordLink() {
        _discordLink.value = DiscordLink.Idle
    }

    override fun unlinkDiscord() {
        discordPreferences.unlink()
    }
}
