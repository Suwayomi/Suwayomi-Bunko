/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import dev.bunko.ui.base.dialog.ChoiceRow
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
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
import dev.bunko.ui.base.dialog.rememberDialogState
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.sources.browse.SourceScreen
import dev.bunko.ui.sources.globalsearch.GlobalSearchViewModel
import dev.bunko.ui.sources.globalsearch.components.GlobalSearchScreenContent
import dev.bunko.ui.stateViewModel
import dev.bunko.ui.viewModel
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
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
            sources = search.sources.collectAsStateWithLifecycle().value,
            isLoading = search.isLoading.collectAsStateWithLifecycle().value,
            results = search.results.collectAsStateWithLifecycle().value,
            query = search.query.collectAsStateWithLifecycle().value,
            pinnedOnly = search.pinnedOnly.collectAsStateWithLifecycle().value,
            setPinnedOnly = search::setPinnedOnly,
            setQuery = search::setQuery,
            submitSearch = search::startSearch,
            onSourceClick = { navigator push SourceScreen(it, search.query.value) },
            onMangaClick = vm::selectTarget,
            onMangaLongClick = { navigator push MangaScreen(it.id) },
            title = stringResource(MR.strings.migrate_title, title),
        )

        val running = vm.running.collectAsStateWithLifecycle().value
        val onTop = navigator.lastItem.key == key
        vm.target.collectAsStateWithLifecycle().value?.let { manga ->
            if (running) {
                MigrationRunningDialog()
            } else if (onTop) {
                val sources = search.sources.collectAsStateWithLifecycle().value
                MigrationDialog(
                    target = manga,
                    fromSource = vm.from.collectAsStateWithLifecycle().value?.source?.displayName,
                    toSource = manga.source?.displayName ?: sources.find { it.id == manga.sourceId }?.displayName,
                    options = vm.options,
                    fromChapters = vm.fromChapters.collectAsStateWithLifecycle().value,
                    targetChapters = vm.targetChapters.collectAsStateWithLifecycle().value,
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
    options: ImmutableList<MigrationOptionToggle>,
    fromChapters: ChapterSummary,
    targetChapters: ChapterSummary,
    onPreview: () -> Unit,
    onDismiss: () -> Unit,
    onMigrate: (replace: Boolean) -> Unit,
) {
    val state = rememberDialogState(target.id, showing = true)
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
            options.forEach { toggle ->
                OptionRow(stringResource(toggle.option.title), toggle.state, toggle.option.subtitle?.let { stringResource(it) })
            }
        }
    }
}

@Composable
private fun OptionRow(
    text: String,
    option: MutableStateFlow<Boolean>,
    supporting: String? = null,
) {
    val checked by option.collectAsStateWithLifecycle()
    ChoiceRow(
        label = text,
        supporting = supporting,
        modifier = Modifier.toggleable(value = checked, role = Role.Checkbox) { option.value = it },
    ) { Checkbox(checked = checked, onCheckedChange = null) }
}

@Composable
private fun MigrationRunningDialog() {
    val state = rememberDialogState(showing = true)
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
