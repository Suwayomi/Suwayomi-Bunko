/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.domain.sync.interactor.GetSyncSettings
import dev.bunko.domain.sync.interactor.SetSyncSettings
import dev.bunko.domain.sync.interactor.SyncWatch
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncSettings
import dev.bunko.domain.sync.model.SyncState
import dev.bunko.domain.sync.model.SyncStatus
import dev.bunko.i18n.MR
import dev.bunko.ui.base.ListScreen
import dev.bunko.ui.base.LoadState
import dev.bunko.ui.base.LoadStateContent
import dev.bunko.ui.base.loaded
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.EditTextPreference
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.PreferenceRowsSkeleton
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.toLoadState
import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.viewModel
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.tatarka.inject.annotations.Inject
import java.text.DateFormat
import java.util.Date
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class SettingsSyncScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsSyncViewModel() }
        val activity = LocalActivity.current as? LifecycleOwner ?: LocalLifecycleOwner.current
        SettingsSyncScreenContent(
            state = vm.settings.collectAsStateWithLifecycle().value,
            status = vm.status.collectAsStateWithLifecycle(activity).value,
            onChange = vm::change,
            onSync = vm::sync,
            onRetry = vm::load,
        )
    }
}

@Inject
class SettingsSyncViewModel(
    private val getSyncSettings: GetSyncSettings,
    private val setSyncSettings: SetSyncSettings,
    getSyncWatch: (CoroutineScope) -> SyncWatch,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    private val _settings = MutableStateFlow<LoadState<SyncSettings>>(LoadState.Loading)
    val settings = _settings.asStateFlow()

    private val syncWatch = getSyncWatch(scope)
    val status = syncWatch.status

    private val writes = Mutex()

    init {
        load()
    }

    fun load() {
        _settings.value = LoadState.Loading
        scope.launch {
            _settings.value = getSyncSettings.await().toLoadState()
            if (_settings.value.loaded != null) syncWatch.look()
        }
    }

    fun change(edit: (SyncSettings) -> SyncSettings) {
        scope.launch {
            writes.withLock {
                val before = _settings.value.loaded ?: return@withLock
                setSyncSettings.await(before, edit(before))
                    .onSuccess { _settings.value = LoadState.Loaded(it) }
                    .onFailure { toastFailure(it) }
            }
        }
    }

    fun sync() =
        syncWatch.start { answer ->
            answer
                .onSuccess { if (it == StartSyncResult.SYNC_DISABLED) toast(MR.strings.sync_disabled.toPlatformString()) }
                .onFailure { toastFailure(it) }
        }
}

@Immutable
private class SyncData(
    val title: StringResource,
    val read: (SyncSettings) -> Boolean,
    val write: SyncSettings.(Boolean) -> SyncSettings,
)

private val SYNC_DATA = listOf(
    SyncData(MR.strings.sync_data_manga, { it.manga }) { copy(manga = it) },
    SyncData(MR.strings.sync_data_chapters, { it.chapters }) { copy(chapters = it) },
    SyncData(MR.strings.sync_data_categories, { it.categories }) { copy(categories = it) },
    SyncData(MR.strings.sync_data_history, { it.history }) { copy(history = it) },
    SyncData(MR.strings.sync_data_tracking, { it.tracking }) { copy(tracking = it) },
)

private val SYNC_INTERVALS = listOf(Duration.ZERO, 30.minutes, 1.hours, 3.hours, 6.hours, 12.hours, 24.hours)

@Composable
fun SettingsSyncScreenContent(
    state: LoadState<SyncSettings>,
    status: SyncStatus?,
    onChange: ((SyncSettings) -> SyncSettings) -> Unit,
    onSync: () -> Unit,
    onRetry: () -> Unit,
) {
    ListScreen(stringResource(MR.strings.settings_sync_screen)) {
        item {
            LoadStateContent(state, skeleton = { PreferenceRowsSkeleton(SKELETON_ROWS) }, retry = onRetry) { settings ->
                Column {
                    SyncServer(settings, onChange)
                    PreferenceSectionHeader(stringResource(MR.strings.sync_section_data))
                    SYNC_DATA.forEach { data ->
                        SwitchPreference(
                            checked = data.read(settings),
                            onCheckedChange = { checked -> onChange { data.write(it, checked) } },
                            title = stringResource(data.title),
                            enabled = settings.enabled,
                        )
                    }
                    PreferenceSectionHeader(stringResource(MR.strings.sync_section_status))
                    SyncNow(settings, status, onSync)
                }
            }
        }
    }
}

@Composable
private fun SyncServer(
    settings: SyncSettings,
    onChange: ((SyncSettings) -> SyncSettings) -> Unit,
) {
    SwitchPreference(
        checked = settings.enabled,
        onCheckedChange = { checked -> onChange { it.copy(enabled = checked) } },
        title = stringResource(MR.strings.sync_enabled),
        subtitle = stringResource(MR.strings.sync_enabled_sub),
    )
    val unset = stringResource(MR.strings.sync_not_set)
    EditTextPreference(
        value = settings.host,
        onSave = { host -> onChange { it.copy(host = host.trim()) } },
        title = stringResource(MR.strings.sync_host),
        subtitle = settings.host.ifBlank { unset },
        enabled = settings.enabled,
        keyboardType = KeyboardType.Uri,
    )
    EditTextPreference(
        value = settings.apiKey,
        onSave = { key -> onChange { it.copy(apiKey = key.trim()) } },
        title = stringResource(MR.strings.sync_api_key),
        subtitle = if (settings.apiKey.isBlank()) unset else stringResource(MR.strings.sync_api_key_set),
        enabled = settings.enabled,
        visualTransformation = PasswordVisualTransformation(),
    )
    val labels = (SYNC_INTERVALS + settings.interval).distinct().sorted().associateWith { intervalLabel(it) }
    ChoicePreference(
        selected = settings.interval,
        onSelect = { interval -> onChange { it.copy(interval = interval) } },
        choices = remember(labels) { labels.toImmutableMap() },
        title = stringResource(MR.strings.sync_interval),
        enabled = settings.enabled,
    )
}

@Composable
private fun SyncNow(
    settings: SyncSettings,
    status: SyncStatus?,
    onSync: () -> Unit,
) {
    val running = status?.isRunning == true
    PreferenceRow(
        title = stringResource(MR.strings.sync_now),
        subtitle = if (settings.isConfigured) statusLabel(status) else stringResource(MR.strings.sync_needs_setup),
        onClick = onSync,
        enabled = settings.isConfigured && !running,
        action = if (running) {
            { CircularProgressIndicator(Modifier.size(24.dp)) }
        } else {
            null
        },
    )
}

@Composable
private fun intervalLabel(interval: Duration): String =
    when {
        interval <= Duration.ZERO -> stringResource(MR.strings.sync_interval_manual)
        interval < 1.hours || interval.inWholeMinutes % 60 != 0L -> stringResource(MR.strings.sync_interval_minutes, interval.inWholeMinutes)
        else -> stringResource(MR.strings.sync_interval_hours, interval.inWholeHours)
    }

@Composable
private fun statusLabel(status: SyncStatus?): String {
    val date = remember(status) {
        status?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it.endDate ?: it.startDate)) }.orEmpty()
    }
    return when (status?.state) {
        null, SyncState.UNKNOWN -> stringResource(MR.strings.sync_status_none)
        SyncState.SUCCESS -> stringResource(MR.strings.sync_status_success, date)
        SyncState.ERROR -> stringResource(MR.strings.sync_status_error, status.errorMessage ?: date)
        SyncState.STARTED, SyncState.CREATING_BACKUP -> stringResource(MR.strings.sync_status_preparing)
        SyncState.DOWNLOADING -> stringResource(MR.strings.sync_status_downloading)
        SyncState.MERGING -> stringResource(MR.strings.sync_status_merging)
        SyncState.UPLOADING -> stringResource(MR.strings.sync_status_uploading)
        SyncState.RESTORING -> stringResource(MR.strings.sync_status_restoring)
    }
}

private const val SKELETON_ROWS = 6
