/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.bunko.domain.chapter.model.formatChapterNumber
import dev.bunko.domain.manga.model.Manga
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogMessage
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.localDateOf
import dev.bunko.ui.base.navigation.ActionItem
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.base.relativeDate
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.manga.MangaScreen
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.components.SkeletonList
import dev.bunko.uicore.components.SkeletonPulseBlock
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.components.rememberSkeletonPulse
import dev.bunko.uicore.image.ImageLoaderImage
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.persistentListOf

class MigrationListScreen(
    private val mangaIds: List<Long>,
    private val sourceIds: List<Long>,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { migrationListViewModel(MigrationListViewModel.Params(mangaIds, sourceIds)) }
        val navigator = LocalNavigator.currentOrThrow
        val state = vm.state.collectAsState().value
        val progress = vm.progress.collectAsState().value
        val loaded = state as? MigrationListState.Loaded
        val searching = loaded?.searching ?: true
        val matched = loaded?.matched?.size ?: 0
        val stopDialog = remember { DialogState() }
        val confirmDialog = remember { DialogState() }
        var replace by remember { mutableStateOf(true) }
        val onTop = navigator.lastItem.key == key

        LaunchedEffect(vm) { vm.finished.collect { navigator.pop() } }
        LaunchedEffect(onTop) { if (onTop) vm.onShown() }
        BackHandler(searching && progress == null, stopDialog::show)

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.statusBars.add(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
            ),
            topBar = {
                Toolbar(
                    stringResource(MR.strings.migrate_list_title, loaded?.searched ?: 0, loaded?.total ?: mangaIds.size),
                    onClose = { if (searching) stopDialog.show() else navigator.pop() },
                    actions = {
                        val ready = !searching && matched > 0 && progress == null
                        persistentListOf(
                            ActionItem(stringResource(MR.strings.migrate_copy_all), Icons.Rounded.ContentCopy, enabled = ready) {
                                replace = false
                                confirmDialog.show()
                            },
                            ActionItem(stringResource(MR.strings.migrate_all), Icons.Rounded.DoneAll, enabled = ready) {
                                replace = true
                                confirmDialog.show()
                            },
                        )
                    },
                )
            },
        ) { padding ->
            LoadStateCrossfade(state, Modifier.padding(padding)) { current ->
                when (current) {
                    MigrationListState.Loading -> SkeletonList(coverHeight = 80.dp, lines = 2)

                    is MigrationListState.Loaded -> if (current.entries.isEmpty()) {
                        EmptyScreen(stringResource(MR.strings.migrate_list_empty), icon = Icons.Rounded.SwapHoriz)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues(),
                        ) {
                            items(current.entries, key = { it.manga.id }, contentType = { "entry" }) { entry ->
                                MigrationEntryItem(
                                    entry = entry,
                                    onOpen = { navigator push MangaScreen(it.id) },
                                    onSearchManually = {
                                        vm.searchManually(entry.manga.id)
                                        navigator push MigrationSearchScreen(entry.manga.id, entry.manga.title)
                                    },
                                    onSkip = { vm.skip(entry.manga.id) },
                                    onMigrate = { vm.migrateNow(entry.manga.id, it) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }

        AppDialog(
            state = confirmDialog,
            title = null,
            confirm = DialogButton(stringResource(if (replace) MR.strings.action_migrate else MR.strings.migrate_copy)) {
                vm.migrateAll(replace)
            },
            dismissText = stringResource(MR.strings.action_cancel),
        ) {
            DialogMessage(stringResource(if (replace) MR.plurals.migrate_all_confirm else MR.plurals.migrate_copy_all_confirm, matched, matched))
        }
        AppDialog(
            state = stopDialog,
            title = stringResource(MR.strings.migrate_stop),
            confirm = DialogButton(stringResource(MR.strings.migrate_stop_confirm)) { navigator.pop() },
            dismissText = stringResource(MR.strings.action_cancel),
        ) {
            DialogMessage(stringResource(MR.strings.migrate_stop_text))
        }
        if (progress != null) MigrationProgressDialog(progress)
    }
}

@Composable
private fun MigrationEntryItem(
    entry: MigrationEntry,
    onOpen: (Manga) -> Unit,
    onSearchManually: () -> Unit,
    onSkip: () -> Unit,
    onMigrate: (replace: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MigrationEntryCard(entry.manga, entry.sourceName, entry.chapters, Modifier.weight(1f), onClick = { onOpen(entry.manga) })
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp).size(20.dp),
            )
            Box(Modifier.weight(1f)) {
                when (val match = entry.match) {
                    MigrationMatchState.Searching -> MatchPlaceholder(stringResource(MR.strings.migrate_searching), loading = true)
                    MigrationMatchState.NotFound -> MatchPlaceholder(stringResource(MR.strings.migrate_no_match), loading = false)
                    is MigrationMatchState.Found -> MigrationEntryCard(match.manga, match.sourceName, match.chapters, onClick = { onOpen(match.manga) })
                }
            }
            EntryMenu(
                found = entry.match is MigrationMatchState.Found,
                onSearchManually = onSearchManually,
                onSkip = onSkip,
                onMigrate = onMigrate,
            )
        }
        HorizontalDivider()
    }
}

@Composable
private fun MigrationEntryCard(
    manga: Manga,
    sourceName: String?,
    chapters: ChapterSummary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ImageLoaderImage(
                manga,
                contentDescription = manga.title,
                modifier = Modifier.height(72.dp).aspectRatio(mangaAspectRatio).clip(RoundedCornerShape(6.dp)),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                manga.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            sourceName ?: stringResource(MR.strings.status_unknown),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ChapterLine(chapters)
    }
}

@Composable
private fun ChapterLine(chapters: ChapterSummary) {
    when (chapters) {
        ChapterSummary.Loading -> SkeletonPulseBlock(rememberSkeletonPulse(), Modifier.fillMaxWidth(0.7f).height(10.dp))
        ChapterSummary.Failed -> Unit
        is ChapterSummary.Loaded -> {
            val latest = chapters.latestNumber?.let(::formatChapterNumber)
            Text(
                if (latest != null) {
                    stringResource(MR.plurals.migrate_entry_chapters, chapters.count, chapters.count, latest)
                } else {
                    stringResource(MR.plurals.manga_num_chapters, chapters.count, chapters.count)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            chapters.latestUpload?.let {
                Text(
                    stringResource(MR.strings.schedule_last_upload, relativeDate(localDateOf(it))),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MatchPlaceholder(
    text: String,
    loading: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EntryMenu(
    found: Boolean,
    onSearchManually: () -> Unit,
    onSkip: () -> Unit,
    onMigrate: (replace: Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, stringResource(MR.strings.action_more_actions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.migrate_search_manually)) },
                onClick = {
                    expanded = false
                    onSearchManually()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.migrate_skip)) },
                onClick = {
                    expanded = false
                    onSkip()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.migrate_now)) },
                enabled = found,
                onClick = {
                    expanded = false
                    onMigrate(true)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(MR.strings.migrate_copy_now)) },
                enabled = found,
                onClick = {
                    expanded = false
                    onMigrate(false)
                },
            )
        }
    }
}

@Composable
private fun MigrationProgressDialog(progress: MigrationProgress) {
    val state = remember { DialogState(showing = true) }
    AppDialog(state = state, title = null, dismissible = false) {
        Column(DialogContentPadding.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                if (progress.total > 1) {
                    stringResource(MR.strings.migrate_progress, progress.done, progress.total)
                } else {
                    stringResource(MR.strings.migrate_running)
                },
            )
            if (progress.total > 1) {
                LinearProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
