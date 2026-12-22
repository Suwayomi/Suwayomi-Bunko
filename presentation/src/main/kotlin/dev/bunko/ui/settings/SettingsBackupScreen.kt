/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.ListScreen
import dev.bunko.uicore.theme.BunkoMetrics
import dev.bunko.ui.base.toastFailure
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.core.io.copyTo
import dev.bunko.core.io.deleteTemp
import dev.bunko.core.io.saveTo
import dev.bunko.core.lang.throwIfCancellation
import dev.bunko.domain.backup.interactor.ExportBackupFile
import dev.bunko.domain.backup.interactor.ImportBackupFile
import dev.bunko.domain.backup.interactor.ValidateBackupFile
import dev.bunko.domain.backup.model.RestoreState
import dev.bunko.domain.backup.model.RestoreStatus
import dev.bunko.i18n.MR
import dev.bunko.ui.base.file.rememberFileChooser
import dev.bunko.ui.base.file.rememberFileSaver
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.viewModel
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import com.diamondedge.logging.logging
import io.ktor.client.plugins.onDownload
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import okio.FileSystem
import okio.Path
import okio.Sink
import okio.Source
import okio.buffer
import kotlin.random.Random
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.dialog.rememberDialogState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import dev.bunko.core.di.ApplicationScope
import dev.bunko.domain.backup.model.MissingSource

class SettingsBackupScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsBackupViewModel() }
        SettingsBackupScreenContent(
            restoreStatus = vm.restoreStatus.collectAsStateWithLifecycle().value,
            creatingStatus = vm.creatingStatus.collectAsStateWithLifecycle().value,
            missingSourceFlow = vm.missingSourceFlow,
            createFlow = vm.createFlow,
            restoreFile = vm::restoreFile,
            restoreBackup = vm::restoreBackup,
            stopRestore = vm::stopRestore,
            exportBackup = vm::exportBackup,
            exportBackupFileFound = vm::exportBackupFileFound,
            exportBackupCancelled = vm::exportBackupCancelled,
        )
    }
}

@Inject
class SettingsBackupViewModel(
    private val validateBackupFile: ValidateBackupFile,
    private val importBackupFile: ImportBackupFile,
    private val exportBackupFile: ExportBackupFile,
    private val appScope: ApplicationScope,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    private val _restoreStatus = MutableStateFlow<Status>(Status.Idle)
    val restoreStatus = _restoreStatus.asStateFlow()

    private val _missingSourceFlow = Channel<Pair<Path, ImmutableList<MissingSource>>>(Channel.BUFFERED)
    val missingSourceFlow = _missingSourceFlow.receiveAsFlow()

    private val _creatingStatus = MutableStateFlow<Status>(Status.Idle)
    val creatingStatus = _creatingStatus.asStateFlow()
    private val _createFlow = Channel<String>(Channel.BUFFERED)
    val createFlow = _createFlow.receiveAsFlow()

    fun restoreFile(source: Source) {
        scope.launch {
            _restoreStatus.value = Status.InProgress(null)
            val file = try {
                FileSystem.SYSTEM_TEMPORARY_DIRECTORY
                    .resolve("bunko.${Random.nextLong()}.tachibk")
                    .also { file ->
                        source.saveTo(file)
                    }
            } catch (e: Exception) {
                log.warn(e) { "Error creating backup file" }
                _restoreStatus.value = Status.Error
                e.throwIfCancellation()
                return@launch
            }

            var handedOff = false
            try {
                validateBackupFile.await(file)
                    .onSuccess { (missingSources) ->
                        handedOff = true
                        if (missingSources.isEmpty()) {
                            restoreBackup(file)
                        } else {
                            _restoreStatus.value = Status.Idle
                            _missingSourceFlow.send(file to missingSources.toImmutableList())
                        }
                    }
                    .onFailure {
                        toastFailure(it)
                        _restoreStatus.value = Status.Error
                    }
            } finally {
                if (!handedOff) file.deleteTemp()
            }
        }
    }

    fun restoreBackup(file: Path) {
        importBackupFile
            .asFlow(file)
            .onStart {
                _restoreStatus.value = Status.InProgress(null)
            }
            .onEach {
                _restoreStatus.value = it.second.toStatus()
            }
            .catch {
                toastFailure(it)
                log.warn(it) { "Error importing backup" }
                _restoreStatus.value = Status.Error
            }
            .onCompletion { file.deleteTemp() }
            .launchIn(scope)
    }

    private fun RestoreStatus.toStatus() =
        when (state) {
            RestoreState.IDLE -> Status.Success
            RestoreState.SUCCESS -> Status.Success
            RestoreState.FAILURE -> Status.Error
            RestoreState.RESTORING_CATEGORIES -> Status.InProgress(0.01f)
            RestoreState.RESTORING_SETTINGS -> Status.InProgress(0.02f)
            RestoreState.RESTORING_MANGA -> Status.InProgress(restoreProgress(completed, total))
            RestoreState.RESTORING_META -> Status.InProgress(1f)
            RestoreState.UNKNOWN -> Status.Error
        }

    fun stopRestore(file: Path?) {
        _restoreStatus.value = Status.Error
        file?.let { scope.launch { it.deleteTemp() } }
    }

    private var createdFile: Path? = null

    fun exportBackup() {
        createdFile?.let { scope.launch { it.deleteTemp() } }
        createdFile = null
        scope.launch {
            _creatingStatus.value = Status.InProgress(null)
            exportBackupFile
                .await(true, true, FileSystem.SYSTEM_TEMPORARY_DIRECTORY) {
                    onDownload { bytesSentTotal, contentLength ->
                        _creatingStatus.value = Status.InProgress(downloadProgress(bytesSentTotal, contentLength))
                    }
                }
                .onSuccess { file ->
                    createdFile = file
                    _createFlow.send(file.name)
                }
                .onFailure {
                    toastFailure(it)
                    _creatingStatus.value = Status.Error
                }
        }
    }

    fun exportBackupFileFound(backupSink: Sink) {
        val file = createdFile ?: return run { _creatingStatus.value = Status.Error }
        createdFile = null
        scope.launch {
            try {
                FileSystem.SYSTEM.source(file).copyTo(backupSink.buffer())
                _creatingStatus.value = Status.Success
            } catch (e: Exception) {
                e.throwIfCancellation()
                log.error(e) { "Error moving created backup" }
                _creatingStatus.value = Status.Error
            } finally {
                file.deleteTemp()
            }
        }
    }

    fun exportBackupCancelled() {
        val file = createdFile ?: return
        createdFile = null
        _creatingStatus.value = Status.Idle
        scope.launch { file.deleteTemp() }
    }

    override fun onDispose() {
        createdFile?.let { appScope.launch { it.deleteTemp() } }
        super.onDispose()
    }

    private companion object {
        private val log = logging()
    }
}

internal fun restoreProgress(
    completed: Int,
    total: Int,
): Float = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 0.99f) else 0f

internal fun downloadProgress(
    sent: Long,
    length: Long?,
): Float? = length?.takeIf { it > 0 }?.let { (sent.toFloat() / it).coerceIn(0f, 0.99f) }

sealed class Status {
    data object Idle : Status()

    data class InProgress(
        val progress: Float?,
    ) : Status()

    data object Success : Status()

    data object Error : Status()
}

@Composable
private fun SettingsBackupScreenContent(
    restoreStatus: Status,
    creatingStatus: Status,
    missingSourceFlow: Flow<Pair<Path, ImmutableList<MissingSource>>>,
    createFlow: Flow<String>,
    restoreFile: (Source) -> Unit,
    restoreBackup: (Path) -> Unit,
    stopRestore: (Path?) -> Unit,
    exportBackup: () -> Unit,
    exportBackupFileFound: (Sink) -> Unit,
    exportBackupCancelled: () -> Unit,
) {
    var backupFile by remember { mutableStateOf<Path?>(null) }
    var missingSources: ImmutableList<MissingSource> by remember { mutableStateOf(persistentListOf()) }
    val dialogState = rememberDialogState()
    val fileSaver = rememberFileSaver(exportBackupFileFound, exportBackupCancelled)
    val fileChooser = rememberFileChooser(restoreFile)
    LaunchedEffect(Unit) {
        launch {
            missingSourceFlow.collect { (backup, sources) ->
                backupFile = backup
                missingSources = sources
                dialogState.show()
            }
        }
        launch {
            createFlow.collect { filename ->
                fileSaver.save(filename)
            }
        }
    }

    ListScreen(stringResource(MR.strings.settings_backup_screen)) {
        item {
            PreferenceFile(
                stringResource(MR.strings.backup_restore),
                stringResource(MR.strings.backup_restore_sub),
                restoreStatus,
            ) {
                fileChooser.launch("gz", "tachibk")
            }
            PreferenceFile(
                stringResource(MR.strings.backup_create),
                stringResource(MR.strings.backup_create_sub),
                creatingStatus,
                exportBackup,
            )
        }
    }
    MissingSourcesDialog(
        dialogState,
        missingSources,
        onPositiveClick = {
            restoreBackup(backupFile ?: return@MissingSourcesDialog)
        },
        onNegativeClick = { stopRestore(backupFile) },
    )
}

@Composable
private fun MissingSourcesDialog(
    state: DialogState,
    missingSources: ImmutableList<MissingSource>,
    onPositiveClick: () -> Unit,
    onNegativeClick: () -> Unit,
) {
    AppDialog(
        state = state,
        title = stringResource(MR.strings.missing_sources),
        confirm = DialogButton(stringResource(MR.strings.action_ok), onClick = onPositiveClick),
        dismissText = stringResource(MR.strings.action_cancel),
        onDismiss = onNegativeClick,
    ) {
        LazyColumn(Modifier.heightIn(max = BunkoMetrics.DialogListMaxHeight)) {
            items(missingSources) { source ->
                Text("${source.name} (${source.id})", style = MaterialTheme.typography.bodyLarge, modifier = DialogContentPadding.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun PreferenceFile(
    title: String,
    subtitle: String,
    status: Status,
    onClick: () -> Unit,
) {
    PreferenceRow(
        title = title,
        onClick = onClick,
        enabled = status !is Status.InProgress,
        subtitle = subtitle,
    ) {
        val modifier = Modifier.align(Alignment.Center)
            .size(24.dp)
        if (status is Status.InProgress) {
            if (status.progress != null && !status.progress.isNaN()) {
                CircularProgressIndicator(
                    progress = { status.progress },
                    modifier = modifier,
                )
            } else {
                CircularProgressIndicator(modifier)
            }
        } else if (status != Status.Idle) {
            when (status) {
                Status.Error -> Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    modifier = modifier,
                    tint = MaterialTheme.colorScheme.error,
                )

                Status.Success -> Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = modifier,
                )

                else -> Unit
            }
        }
    }
}
