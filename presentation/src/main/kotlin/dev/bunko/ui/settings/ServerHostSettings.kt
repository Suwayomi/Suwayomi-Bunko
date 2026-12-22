/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.core.axiom.SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS
import dev.bunko.core.axiom.SUWAYOMI_PORTS
import dev.bunko.core.axiom.SUWAYOMI_SOURCES_IN_PARALLEL
import dev.bunko.domain.settings.interactor.SetSettings
import dev.bunko.domain.settings.model.AuthMode
import dev.bunko.domain.settings.model.SetSettingsInput
import dev.bunko.domain.settings.model.Settings
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.dialog.rememberDialogState
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.EditTextPreference
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.uicore.components.keyboardHandler
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalTime

@Stable
class ServerSettings(
    private val setSettings: SetSettings,
    private val scope: CoroutineScope,
    initial: Settings,
    private val onError: (Throwable) -> Unit,
) {
    private val _settings = MutableStateFlow(initial)
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val writes = Mutex()

    fun set(input: SetSettingsInput) {
        scope.launch {
            writes.withLock {
                setSettings.await(input).onSuccess { _settings.value = it }.onFailure(onError)
            }
        }
    }
}

@Immutable
sealed class HostSetting(
    val field: String,
    val title: StringResource,
    val enabledBy: ((Settings) -> Boolean)?,
) {
    @Composable
    abstract fun Content(
        settings: Settings,
        enabled: Boolean,
        set: (SetSettingsInput) -> Unit,
    )

    class Toggle(
        field: String,
        title: StringResource,
        private val subtitle: StringResource? = null,
        val read: (Settings) -> Boolean,
        val write: (Boolean) -> SetSettingsInput,
        enabledBy: ((Settings) -> Boolean)? = null,
    ) : HostSetting(field, title, enabledBy) {
        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) = SwitchPreference(
            checked = read(settings),
            onCheckedChange = { set(write(it)) },
            title = stringResource(title),
            subtitle = subtitle?.let { stringResource(it) },
            enabled = enabled,
        )
    }

    class Entry(
        field: String,
        title: StringResource,
        private val valueSubtitle: StringResource? = null,
        private val secret: Boolean = false,
        val read: (Settings) -> String,
        val write: (String) -> SetSettingsInput,
        enabledBy: ((Settings) -> Boolean)? = null,
    ) : HostSetting(field, title, enabledBy) {
        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) {
            val value = read(settings)
            EditTextPreference(
                value = value,
                onSave = { set(write(it)) },
                title = stringResource(title),
                subtitle = valueSubtitle?.let { stringResource(it, value) },
                enabled = enabled,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            )
        }
    }

    class Whole(
        field: String,
        title: StringResource,
        private val subtitle: StringResource? = null,
        private val valueSubtitle: StringResource? = null,
        val range: IntRange = 0..Int.MAX_VALUE,
        val read: (Settings) -> Int,
        val write: (Int) -> SetSettingsInput,
        enabledBy: ((Settings) -> Boolean)? = null,
    ) : HostSetting(field, title, enabledBy) {
        fun parse(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in range }

        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) {
            val value = read(settings).toString()
            EditTextPreference(
                value = value,
                onSave = { text -> parse(text)?.let { set(write(it)) } },
                title = stringResource(title),
                subtitle = valueSubtitle?.let { stringResource(it, value) } ?: subtitle?.let { stringResource(it) },
                enabled = enabled,
                accepts = { parse(it) != null },
                hint = if (range.last == Int.MAX_VALUE) {
                    stringResource(MR.strings.setting_range_at_least, range.first)
                } else {
                    stringResource(MR.strings.setting_range_whole, range.first, range.last)
                },
                keyboardType = KeyboardType.Number,
            )
        }
    }

    class Hours(
        field: String,
        title: StringResource,
        private val subtitle: StringResource,
        val least: Double,
        val read: (Settings) -> Double,
        val write: (Double) -> SetSettingsInput,
    ) : HostSetting(field, title, null) {
        fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it == 0.0 || (it.isFinite() && it >= least) }

        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) = EditTextPreference(
            value = read(settings).toString(),
            onSave = { text -> parse(text)?.let { set(write(it)) } },
            title = stringResource(title),
            subtitle = stringResource(subtitle),
            enabled = enabled,
            accepts = { parse(it) != null },
            hint = stringResource(MR.strings.setting_range_update_interval, least.toString()),
            keyboardType = KeyboardType.Decimal,
        )
    }

    class Choice<T>(
        field: String,
        title: StringResource,
        private val subtitle: StringResource? = null,
        val values: List<T>,
        private val label: @Composable (T) -> String,
        val read: (Settings) -> T,
        val write: (T) -> SetSettingsInput,
        enabledBy: ((Settings) -> Boolean)? = null,
    ) : HostSetting(field, title, enabledBy) {
        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) {
            val labels = values.map { label(it) }
            ChoicePreference(
                selected = read(settings),
                onSelect = { set(write(it)) },
                choices = remember(labels) { values.zip(labels).toMap().toImmutableMap() },
                title = stringResource(title),
                subtitle = subtitle?.let { stringResource(it) },
                enabled = enabled,
            )
        }
    }

    class Repos(
        val read: (Settings) -> List<String>,
        val write: (List<String>) -> SetSettingsInput,
    ) : HostSetting("extensionRepos", MR.strings.extension_repos, null) {
        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) {
            val dialog = rememberDialogState()
            PreferenceRow(
                stringResource(title),
                subtitle = stringResource(MR.strings.extension_repos_sub),
                onClick = dialog::show,
            )
            ExtensionReposDialog(dialog, read(settings), onSetRepos = { set(write(it)) })
        }
    }

    class BackupTime(
        val read: (Settings) -> String,
        val write: (String) -> SetSettingsInput,
    ) : HostSetting("backupTime", MR.strings.backup_time, null) {
        @Composable
        override fun Content(
            settings: Settings,
            enabled: Boolean,
            set: (SetSettingsInput) -> Unit,
        ) {
            val dialog = rememberDialogState()
            val backupTime = read(settings)
            PreferenceRow(
                title = stringResource(title),
                subtitle = formatBackupTime(parseBackupTime(backupTime)) + " · " + stringResource(MR.strings.backup_time_sub),
                onClick = dialog::show,
            )
            BackupTimeDialog(dialog, backupTime, onSetTime = { set(write(it)) })
        }
    }
}

private val socks: (Settings) -> Boolean = { it.socksProxyEnabled }
private val auth: (Settings) -> Boolean = { it.authMode != AuthMode.NONE }
private val flareSolverr: (Settings) -> Boolean = { it.flareSolverrEnabled }

val HOST_SETTINGS: List<HostSetting> = listOf(
    HostSetting.Entry("ip", MR.strings.host_ip, MR.strings.host_ip_sub, read = { it.ip }, write = { SetSettingsInput(ip = it) }),
    HostSetting.Whole(
        "port", MR.strings.host_port, valueSubtitle = MR.strings.host_port_sub, range = SUWAYOMI_PORTS,
        read = { it.port }, write = { SetSettingsInput(port = it) },
    ),
    HostSetting.Repos(read = { it.extensionRepos }, write = { SetSettingsInput(extensionRepos = it) }),
    HostSetting.Toggle(
        "socksProxyEnabled", MR.strings.host_socks_enabled,
        read = { it.socksProxyEnabled }, write = { SetSettingsInput(socksProxyEnabled = it) },
    ),
    HostSetting.Entry(
        "socksProxyHost", MR.strings.host_socks_host, MR.strings.host_socks_host_sub,
        read = { it.socksProxyHost }, write = { SetSettingsInput(socksProxyHost = it) }, enabledBy = socks,
    ),
    HostSetting.Entry(
        "socksProxyPort", MR.strings.host_socks_port, MR.strings.host_socks_port_sub,
        read = { it.socksProxyPort }, write = { SetSettingsInput(socksProxyPort = it) }, enabledBy = socks,
    ),
    HostSetting.Entry(
        "socksProxyUsername", MR.strings.host_socks_username,
        read = { it.socksProxyUsername }, write = { SetSettingsInput(socksProxyUsername = it) }, enabledBy = socks,
    ),
    HostSetting.Entry(
        "socksProxyPassword", MR.strings.host_socks_password, secret = true,
        read = { it.socksProxyPassword }, write = { SetSettingsInput(socksProxyPassword = it) }, enabledBy = socks,
    ),
    HostSetting.Choice(
        "socksProxyVersion", MR.strings.host_socks_version, values = listOf(4, 5), label = { "SOCKS$it" },
        read = { it.socksProxyVersion }, write = { SetSettingsInput(socksProxyVersion = it) }, enabledBy = socks,
    ),
    HostSetting.Hours(
        "globalUpdateInterval", MR.strings.global_update_interval, MR.strings.global_update_interval_sub,
        least = SUWAYOMI_MIN_UPDATE_INTERVAL_HOURS,
        read = { it.globalUpdateInterval }, write = { SetSettingsInput(globalUpdateInterval = it) },
    ),
    HostSetting.Toggle(
        "updateMangas", MR.strings.update_manga_info, MR.strings.update_manga_info_sub,
        read = { it.updateMangas }, write = { SetSettingsInput(updateMangas = it) },
    ),
    HostSetting.Toggle(
        "excludeCompleted", MR.strings.exclude_completed, MR.strings.exclude_completed_sub,
        read = { it.excludeCompleted }, write = { SetSettingsInput(excludeCompleted = it) },
    ),
    HostSetting.Toggle(
        "excludeUnreadChapters", MR.strings.exclude_unread, MR.strings.exclude_unread_sub,
        read = { it.excludeUnreadChapters }, write = { SetSettingsInput(excludeUnreadChapters = it) },
    ),
    HostSetting.Toggle(
        "excludeNotStarted", MR.strings.exclude_not_started, MR.strings.exclude_not_started_sub,
        read = { it.excludeNotStarted }, write = { SetSettingsInput(excludeNotStarted = it) },
    ),
    HostSetting.Whole(
        "maxSourcesInParallel", MR.strings.max_sources_parallel, MR.strings.max_sources_parallel_sub, range = SUWAYOMI_SOURCES_IN_PARALLEL,
        read = { it.maxSourcesInParallel }, write = { SetSettingsInput(maxSourcesInParallel = it) },
    ),
    HostSetting.Toggle(
        "downloadAsCbz", MR.strings.host_download_as_cbz, MR.strings.host_download_as_cbz_sub,
        read = { it.downloadAsCbz }, write = { SetSettingsInput(downloadAsCbz = it) },
    ),
    HostSetting.Toggle(
        "autoDownloadNewChapters", MR.strings.download_new_chapters,
        read = { it.autoDownloadNewChapters }, write = { SetSettingsInput(autoDownloadNewChapters = it) },
    ),
    HostSetting.Whole(
        "autoDownloadNewChaptersLimit", MR.strings.download_chapter_limit, MR.strings.download_chapter_limit_sub,
        read = { it.autoDownloadNewChaptersLimit }, write = { SetSettingsInput(autoDownloadNewChaptersLimit = it) },
    ),
    HostSetting.Toggle(
        "excludeEntryWithUnreadChapters", MR.strings.ignore_unread_entries,
        read = { it.excludeEntryWithUnreadChapters }, write = { SetSettingsInput(excludeEntryWithUnreadChapters = it) },
    ),
    HostSetting.Toggle(
        "debugLogsEnabled", MR.strings.host_debug_logging, MR.strings.host_debug_logging_sub,
        read = { it.debugLogsEnabled }, write = { SetSettingsInput(debugLogsEnabled = it) },
    ),
    HostSetting.Toggle(
        "systemTrayEnabled", MR.strings.host_system_tray, MR.strings.host_system_tray_sub,
        read = { it.systemTrayEnabled }, write = { SetSettingsInput(systemTrayEnabled = it) },
    ),
    HostSetting.Toggle(
        "initialOpenInBrowserEnabled", MR.strings.host_open_in_browser, MR.strings.host_open_in_browser_sub,
        read = { it.initialOpenInBrowserEnabled }, write = { SetSettingsInput(initialOpenInBrowserEnabled = it) },
    ),
    HostSetting.Whole(
        "backupInterval", MR.strings.backup_interval, MR.strings.backup_interval_sub,
        read = { it.backupInterval }, write = { SetSettingsInput(backupInterval = it) },
    ),
    HostSetting.Whole(
        "backupTTL", MR.strings.backup_ttl, MR.strings.backup_ttl_sub,
        read = { it.backupTTL }, write = { SetSettingsInput(backupTTL = it) },
    ),
    HostSetting.BackupTime(read = { it.backupTime }, write = { SetSettingsInput(backupTime = it) }),
    HostSetting.Choice(
        "authMode", MR.strings.host_auth, MR.strings.host_auth_sub,
        values = AuthMode.entries - AuthMode.UNKNOWN__, label = { stringResource(it.label) },
        read = { it.authMode }, write = { SetSettingsInput(authMode = it) },
    ),
    HostSetting.Entry(
        "authUsername", MR.strings.host_auth_username,
        read = { it.authUsername }, write = { SetSettingsInput(authUsername = it) }, enabledBy = auth,
    ),
    HostSetting.Entry(
        "authPassword", MR.strings.host_auth_password, secret = true,
        read = { it.authPassword }, write = { SetSettingsInput(authPassword = it) }, enabledBy = auth,
    ),
    HostSetting.Toggle(
        "flareSolverrEnabled", MR.strings.flaresolverr_enabled, MR.strings.flaresolverr_enabled_sub,
        read = { it.flareSolverrEnabled }, write = { SetSettingsInput(flareSolverrEnabled = it) },
    ),
    HostSetting.Entry(
        "flareSolverrUrl", MR.strings.flaresolverr_url,
        read = { it.flareSolverrUrl }, write = { SetSettingsInput(flareSolverrUrl = it) }, enabledBy = flareSolverr,
    ),
    HostSetting.Whole(
        "flareSolverrTimeout", MR.strings.flaresolverr_timeout,
        read = { it.flareSolverrTimeout }, write = { SetSettingsInput(flareSolverrTimeout = it) }, enabledBy = flareSolverr,
    ),
    HostSetting.Entry(
        "flareSolverrSessionName", MR.strings.flaresolverr_session_name,
        read = { it.flareSolverrSessionName }, write = { SetSettingsInput(flareSolverrSessionName = it) }, enabledBy = flareSolverr,
    ),
    HostSetting.Whole(
        "flareSolverrSessionTtl", MR.strings.flaresolverr_session_ttl,
        read = { it.flareSolverrSessionTtl }, write = { SetSettingsInput(flareSolverrSessionTtl = it) }, enabledBy = flareSolverr,
    ),
)

private val AuthMode.label: StringResource
    get() = when (this) {
        AuthMode.NONE -> MR.strings.no_auth
        AuthMode.BASIC_AUTH -> MR.strings.basic_auth
        AuthMode.SIMPLE_LOGIN -> MR.strings.simple_auth
        AuthMode.UI_LOGIN -> MR.strings.ui_login
        AuthMode.UNKNOWN__ -> MR.strings.status_unknown
    }

fun LazyListScope.ServerSettingsItems(serverSettings: ServerSettings) {
    items(HOST_SETTINGS, key = { "host:${it.field}" }, contentType = { it::class }) { row ->
        val settings by serverSettings.settings.collectAsStateWithLifecycle()
        row.Content(settings, enabled = row.enabledBy?.invoke(settings) ?: true, set = serverSettings::set)
    }
}

private val repoRegex =
    (
        "https:\\/\\/(?>www\\.|raw\\.)?(github|githubusercontent)\\.com" +
            "\\/([^\\/]+)\\/([^\\/]+)(?>(?>\\/tree|\\/blob)?\\/([^\\/\\n]*))?(?>\\/([^\\/\\n]*\\.json)?)?"
    ).toRegex()

@Composable
fun ExtensionReposDialog(
    state: DialogState,
    extensionRepos: List<String>,
    onSetRepos: (List<String>) -> Unit,
) {
    val repos = remember(state.isShowing) {
        extensionRepos.distinct().toMutableStateList()
    }
    var newRepo by remember(state.isShowing) { mutableStateOf("") }
    AppDialog(
        state = state,
        title = stringResource(MR.strings.extension_repos),
        confirm = DialogButton(stringResource(MR.strings.action_ok)) { onSetRepos(repos.toList()) },
        dismissText = stringResource(MR.strings.action_cancel),
    ) {
        val repoMatches by remember { derivedStateOf { newRepo.matches(repoRegex) } }
        val canAdd by remember { derivedStateOf { repoMatches && newRepo !in repos } }
        val addRepo = {
            if (canAdd) {
                repos.add(newRepo)
                newRepo = ""
            }
        }
        Row(DialogContentPadding.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newRepo,
                onValueChange = { newRepo = it },
                singleLine = true,
                isError = newRepo.isNotBlank() && !repoMatches,
                modifier = Modifier.weight(1f).keyboardHandler(singleLine = true, enterAction = { addRepo() }),
            )
            IconButton(onClick = addRepo, enabled = canAdd) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(MR.strings.action_add))
            }
        }
        LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
            items(repos, key = { it }) { item ->
                Row(DialogContentPadding.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { repos.remove(item) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(MR.strings.action_delete))
                    }
                }
            }
        }
    }
}

@Composable
fun BackupTimeDialog(
    state: DialogState,
    backupTime: String,
    onSetTime: (String) -> Unit,
) {
    val time = remember(state.isShowing, backupTime) { parseBackupTime(backupTime) }
    if (!state.isShowing) return
    val picker = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
    AppDialog(
        state = state,
        title = stringResource(MR.strings.backup_time),
        confirm = DialogButton(stringResource(MR.strings.action_ok)) {
            onSetTime(formatBackupTime(LocalTime(picker.hour, picker.minute)))
        },
        dismissText = stringResource(MR.strings.action_cancel),
    ) {
        TimePicker(picker, modifier = DialogContentPadding.align(Alignment.CenterHorizontally))
    }
}

private val MIDNIGHT = LocalTime(0, 0)

internal fun parseBackupTime(value: String): LocalTime {
    val parts = value.trim().split(':')
    if (parts.size != 2) return MIDNIGHT
    val hour = parts[0].toIntOrNull() ?: return MIDNIGHT
    val minute = parts[1].toIntOrNull() ?: return MIDNIGHT
    if (hour !in 0..23 || minute !in 0..59) return MIDNIGHT
    return LocalTime(hour, minute)
}

internal fun formatBackupTime(time: LocalTime): String =
    time.hour.toString().padStart(2, '0') + ":" + time.minute.toString().padStart(2, '0')
