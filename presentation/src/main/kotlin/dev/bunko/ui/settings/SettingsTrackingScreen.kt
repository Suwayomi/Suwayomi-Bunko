/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.uicore.resources.rememberLabels
import dev.bunko.ui.base.ListScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunko.domain.track.model.Tracker
import dev.bunko.i18n.MR
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.manga.tracking.TrackerLogo
import dev.bunko.ui.manga.tracking.trackerIconUrl
import dev.bunko.ui.settings.tracking.CredentialsDialog
import dev.bunko.ui.settings.tracking.DiscordLink
import dev.bunko.ui.settings.tracking.DiscordTokenDialog
import dev.bunko.ui.settings.tracking.LogoutDialog
import dev.bunko.ui.settings.tracking.SettingsTrackingViewModel
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.loaded
import dev.bunko.ui.base.prefs.PreferenceRowsSkeleton
import dev.bunko.ui.viewModel
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.settings.tracking.DiscordPreferenceRows
import dev.bunko.ui.settings.tracking.TrackingActions
import dev.bunko.ui.settings.tracking.TrackingState
import dev.bunko.uicore.resources.stringResource

class SettingsTrackingScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsTrackingViewModel() }
        SettingsTrackingScreenContent(
            state = vm.state.collectAsStateWithLifecycle().value,
            discord = vm.discord,
            serverUrl = vm.serverUrl,
            actions = vm,
        )
    }
}

@Composable
private fun SettingsTrackingScreenContent(
    state: TrackingState,
    discord: DiscordPreferenceRows,
    serverUrl: String,
    actions: TrackingActions,
) {
    val trackers = state.trackers
    val discordUsername = state.discordUsername
    val uriHandler = LocalUriHandler.current
    var logoutOfId by rememberSaveable { mutableStateOf<Int?>(null) }
    val logoutOf = logoutOfId?.let { id -> trackers.loaded?.find { it.id == id } }
    var tokenDialog by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(discordUsername) {
        if (discordUsername.isNotEmpty()) tokenDialog = false
    }

    ListScreen(stringResource(MR.strings.settings_tracking_screen)) {
        item { PreferenceSectionHeader(stringResource(MR.strings.settings_tracking_trackers)) }
        item {
            Text(
                stringResource(MR.strings.settings_tracking_trackers_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        when (val current = trackers) {
            LoadState.Loading -> item { PreferenceRowsSkeleton(rows = 3) }

            is LoadState.Failed -> item {
                PreferenceRow(
                    title = stringResource(current.reason),
                    subtitle = stringResource(MR.strings.action_retry),
                    onClick = actions::loadTrackers,
                )
            }

            is LoadState.Loaded -> items(current.value, key = { it.id }) { tracker ->
                TrackerRow(
                    tracker = tracker,
                    serverUrl = serverUrl,
                    onLogin = { actions.login(tracker)?.let { url -> runCatching { uriHandler.openUri(url) } } },
                    onLogout = { logoutOfId = tracker.id },
                )
            }
        }

        item { PreferenceSectionHeader(stringResource(MR.strings.discord)) }
        item { PreferenceRow(
                title = stringResource(MR.strings.discord_disclaimer_title),
                subtitle = stringResource(MR.strings.discord_disclaimer),
            ) }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.discord_account),
                subtitle = if (discordUsername.isEmpty()) {
                    stringResource(MR.strings.discord_not_linked)
                } else {
                    stringResource(MR.strings.discord_linked_as, discordUsername)
                },
                onClick = { if (discordUsername.isEmpty()) tokenDialog = true },
                action = if (discordUsername.isEmpty()) {
                    null
                } else {
                    {
                        TextButton(onClick = actions::unlinkDiscord, Modifier.align(Alignment.Center)) {
                            Text(stringResource(MR.strings.discord_unlink))
                        }
                    }
                },
            )
        }
        item {
            SwitchPreference(
                preference = discord.enabled,
                title = stringResource(MR.strings.discord_rpc),
                subtitle = stringResource(
                    if (state.incognito) MR.strings.discord_rpc_incognito else MR.strings.discord_rpc_sub,
                ),
                enabled = discordUsername.isNotEmpty(),
            )
        }
        item {
            ChoicePreference(
                preference = discord.status,
                choices = rememberLabels(discord.statusChoices),
                title = stringResource(MR.strings.discord_status),
                enabled = discordUsername.isNotEmpty(),
            )
        }
        item {
            SwitchPreference(
                preference = discord.showChapter,
                title = stringResource(MR.strings.discord_show_chapter),
                enabled = discordUsername.isNotEmpty(),
            )
        }
        item {
            SwitchPreference(
                preference = discord.showTimestamp,
                title = stringResource(MR.strings.discord_show_timestamp),
                enabled = discordUsername.isNotEmpty(),
            )
        }
        item {
            SwitchPreference(
                preference = discord.showCover,
                title = stringResource(MR.strings.discord_show_cover),
                subtitle = stringResource(MR.strings.discord_show_cover_sub),
                enabled = discordUsername.isNotEmpty(),
            )
        }
    }

    state.credentialsFor?.let { tracker ->
        CredentialsDialog(
            trackerName = tracker.name,
            onDismiss = actions::dismissCredentials,
            onConfirm = { username, password -> actions.loginCredentials(tracker, username, password) },
        )
    }
    logoutOf?.let { tracker ->
        LogoutDialog(
            trackerName = tracker.name,
            onDismiss = { logoutOfId = null },
            onConfirm = {
                logoutOfId = null
                actions.logout(tracker)
            },
        )
    }
    if (tokenDialog) {
        DiscordTokenDialog(
            checking = state.discordLink == DiscordLink.Checking,
            error = (state.discordLink as? DiscordLink.Failed)?.message?.let { stringResource(it) },
            onDismiss = {
                tokenDialog = false
                actions.resetDiscordLink()
            },
            onConfirm = actions::linkDiscord,
        )
    }
}

@Composable
private fun TrackerRow(
    tracker: Tracker,
    serverUrl: String,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
) {
    val loggedIn = tracker.isLoggedIn && !tracker.isTokenExpired
    PreferenceRow(
        title = tracker.name,
        subtitle = stringResource(
            when {
                loggedIn -> MR.strings.tracker_logged_in
                tracker.isLoggedIn -> MR.strings.tracker_token_expired
                else -> MR.strings.tracker_logged_out
            },
        ),
        onClick = if (loggedIn) onLogout else onLogin,
        action = {
            Box(Modifier.align(Alignment.Center)) {
                TrackerLogo(remember(serverUrl, tracker.icon) { trackerIconUrl(serverUrl, tracker.icon) }, tracker.name, 36.dp)
            }
        },
    )
}
