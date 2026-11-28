/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.bunko.domain.manga.model.Manga
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogMessage
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.sources.browse.SourceScreen
import dev.bunko.ui.sources.globalsearch.GlobalSearchViewModel
import dev.bunko.ui.sources.globalsearch.components.GlobalSearchScreenContent
import dev.bunko.ui.stateViewModel
import dev.bunko.ui.viewModel
import dev.bunko.uicore.resources.stringResource
import kotlinx.coroutines.flow.MutableStateFlow

class MigrationSearchScreen(
    private val mangaId: Long,
    private val title: String,
    private val targetId: Long? = null,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val search = stateViewModel {
            globalSearchViewModel(it, GlobalSearchViewModel.Params(title))
        }
        val vm = viewModel { migrationViewModel(MigrationViewModel.Params(mangaId, targetId)) }
        val navigator = LocalNavigator.currentOrThrow

        LaunchedEffect(vm) {
            vm.finished.collect { migrated ->
                navigator.pop()
                if (navigator.lastItem is MangaScreen) navigator.replace(MangaScreen(migrated.id))
            }
        }

        GlobalSearchScreenContent(
            sources = search.sources.collectAsState().value,
            isLoading = search.isLoading.collectAsState().value,
            results = search.results,
            query = search.query.collectAsState().value,
            pinnedOnly = search.pinnedOnly.collectAsState().value,
            setPinnedOnly = search::setPinnedOnly,
            setQuery = search::setQuery,
            submitSearch = search::startSearch,
            onSourceClick = { navigator push SourceScreen(it, search.query.value) },
            onMangaClick = vm::selectTarget,
            onMangaLongClick = { navigator push MangaScreen(it.id) },
            title = stringResource(MR.strings.migrate_title, title),
        )

        val running = vm.running.collectAsState().value
        val onTop = navigator.lastItem.key == key
        vm.target.collectAsState().value?.let { manga ->
            if (running) {
                MigrationRunningDialog()
            } else if (onTop) {
                val sources = search.sources.collectAsState().value
                MigrationDialog(
                    target = manga,
                    fromSource = vm.from.collectAsState().value?.source?.displayName,
                    toSource = manga.source?.displayName ?: sources.find { it.id == manga.sourceId }?.displayName,
                    chapters = vm.chapters,
                    categories = vm.categories,
                    tracking = vm.tracking,
                    entrySettings = vm.entrySettings,
                    deleteDownloads = vm.deleteDownloads,
                    fromChapters = vm.fromChapters.collectAsState().value,
                    targetChapters = vm.targetChapters.collectAsState().value,
                    onPreview = { navigator push MangaScreen(manga.id) },
                    onDismiss = { vm.selectTarget(null) },
                    onMigrate = { replace -> vm.migrate(manga, replace) },
                )
            }
        }
    }
}

@Composable
private fun MigrationDialog(
    target: Manga,
    fromSource: String?,
    toSource: String?,
    chapters: MutableStateFlow<Boolean>,
    categories: MutableStateFlow<Boolean>,
    tracking: MutableStateFlow<Boolean>,
    entrySettings: MutableStateFlow<Boolean>,
    deleteDownloads: MutableStateFlow<Boolean>,
    fromChapters: ChapterSummary,
    targetChapters: ChapterSummary,
    onPreview: () -> Unit,
    onDismiss: () -> Unit,
    onMigrate: (replace: Boolean) -> Unit,
) {
    val state = remember(target.id) { DialogState(showing = true) }
    AppDialog(
        state = state,
        title = stringResource(MR.strings.migrate_dialog_title, target.title),
        confirm = DialogButton(stringResource(MR.strings.action_migrate)) { onMigrate(true) },
        neutral = DialogButton(stringResource(MR.strings.migrate_copy)) { onMigrate(false) },
        dismissText = stringResource(MR.strings.action_cancel),
        onDismiss = onDismiss,
        dismissOnConfirm = false,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val unknown = stringResource(MR.strings.status_unknown)
            MigrationComparison(
                fromSource = fromSource ?: unknown,
                toSource = toSource ?: unknown,
                from = fromChapters,
                to = targetChapters,
                onPreview = onPreview,
            )
            DialogMessage(stringResource(MR.strings.migrate_dialog_text))
            OptionRow(stringResource(MR.strings.migrate_option_chapters), chapters)
            OptionRow(stringResource(MR.strings.migrate_option_categories), categories)
            OptionRow(stringResource(MR.strings.migrate_option_tracking), tracking)
            OptionRow(stringResource(MR.strings.migrate_option_entry_settings), entrySettings)
            OptionRow(stringResource(MR.strings.migrate_option_delete_downloads), deleteDownloads, stringResource(MR.strings.migrate_option_migrate_only))
        }
    }
}

@Composable
private fun OptionRow(
    text: String,
    option: MutableStateFlow<Boolean>,
    supporting: String? = null,
) {
    val checked by option.collectAsState()
    Row(
        Modifier.fillMaxWidth().clickable { option.value = !checked }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(text)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MigrationRunningDialog() {
    val state = remember { DialogState(showing = true) }
    AppDialog(state = state, title = null, dismissible = false) {
        Row(
            DialogContentPadding.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator()
            Text(stringResource(MR.strings.migrate_running))
        }
    }
}
