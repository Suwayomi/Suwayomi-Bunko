/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.bunko.i18n.MR
import dev.bunko.ui.base.ListSectionHeader
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.base.prefs.EditTextPreference
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.components.SkeletonList
import dev.bunko.uicore.image.ImageLoaderImage
import dev.bunko.uicore.resources.stringResource

class MigrationConfigScreen(
    private val mangaIds: List<Long>,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { migrationConfigViewModel() }
        val navigator = LocalNavigator.currentOrThrow
        val state = vm.state.collectAsState().value
        val selectedIds = (state as? MigrationConfigState.Loaded)?.selectedIds.orEmpty()

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.statusBars.add(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
            ),
            topBar = { Toolbar(stringResource(MR.plurals.migrate_config_title, mangaIds.size, mangaIds.size)) },
            floatingActionButton = {
                if (selectedIds.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        text = { Text(stringResource(MR.strings.action_continue)) },
                        icon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                        onClick = { navigator.replace(MigrationListScreen(mangaIds, selectedIds)) },
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
                    )
                }
            },
        ) { padding ->
            LoadStateCrossfade(state, Modifier.padding(padding)) { current ->
                when (current) {
                    MigrationConfigState.Loading -> SkeletonList(coverHeight = 40.dp, lines = 1)
                    is MigrationConfigState.Loaded -> MigrationConfigList(vm, current)
                }
            }
        }
    }
}

@Composable
private fun MigrationConfigList(
    vm: MigrationConfigViewModel,
    state: MigrationConfigState.Loaded,
) {
    val selectedCount = state.sources.count { it.selected }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
            .add(WindowInsets(bottom = 88.dp))
            .asPaddingValues(),
    ) {
        item(key = "data", contentType = "header") { ListSectionHeader(stringResource(MR.strings.migrate_config_data)) }
        item(key = "chapters", contentType = "pref") { SwitchPreference(vm.chapters, stringResource(MR.strings.migrate_option_chapters)) }
        item(key = "categories", contentType = "pref") { SwitchPreference(vm.categories, stringResource(MR.strings.migrate_option_categories)) }
        item(key = "tracking", contentType = "pref") { SwitchPreference(vm.tracking, stringResource(MR.strings.migrate_option_tracking)) }
        item(key = "entrySettings", contentType = "pref") { SwitchPreference(vm.entrySettings, stringResource(MR.strings.migrate_option_entry_settings)) }
        item(key = "downloads", contentType = "pref") {
            SwitchPreference(
                vm.deleteDownloads,
                stringResource(MR.strings.migrate_option_delete_downloads),
                subtitle = stringResource(MR.strings.migrate_option_migrate_only),
            )
        }
        item(key = "options", contentType = "header") { ListSectionHeader(stringResource(MR.strings.migrate_config_options)) }
        item(key = "keywords", contentType = "pref") {
            val keywords = vm.keywords.collectAsState().value
            EditTextPreference(
                vm.keywords,
                stringResource(MR.strings.migrate_keywords),
                subtitle = keywords.ifBlank { stringResource(MR.strings.migrate_keywords_none) },
            )
        }
        item(key = "byChapter", contentType = "pref") {
            SwitchPreference(
                vm.byChapterNumber,
                stringResource(MR.strings.migrate_by_chapter_number),
                subtitle = stringResource(MR.strings.migrate_by_chapter_number_sub),
            )
        }
        item(key = "hideUnmatched", contentType = "pref") { SwitchPreference(vm.hideUnmatched, stringResource(MR.strings.migrate_hide_unmatched)) }
        item(key = "hideNotNewer", contentType = "pref") { SwitchPreference(vm.hideNotNewer, stringResource(MR.strings.migrate_hide_not_newer)) }
        item(key = "sources", contentType = "header") { ListSectionHeader(stringResource(MR.strings.migrate_config_sources)) }
        item(key = "quick", contentType = "quick") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(onClick = vm::selectAll, label = { Text(stringResource(MR.strings.action_select_all)) })
                AssistChip(onClick = vm::selectNone, label = { Text(stringResource(MR.strings.migrate_select_none)) })
                AssistChip(onClick = vm::selectPinned, label = { Text(stringResource(MR.strings.migrate_select_pinned)) })
            }
        }
        if (state.sources.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                Text(
                    stringResource(MR.strings.migrate_no_sources),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        itemsIndexed(state.sources, key = { _, it -> it.source.id }, contentType = { _, _ -> "source" }) { index, item ->
            MigrationTargetSourceItem(
                item = item,
                canMoveUp = item.selected && index > 0,
                canMoveDown = item.selected && index < selectedCount - 1,
                onToggle = { vm.toggle(item.source.id) },
                onMove = { vm.move(item.source.id, it) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun MigrationTargetSourceItem(
    item: MigrationTargetSource,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onMove: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = item.source
    Row(
        modifier.fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = item.selected, onCheckedChange = { onToggle() })
        ImageLoaderImage(
            data = source,
            contentDescription = source.displayName,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
            filterQuality = FilterQuality.Medium,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                source.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                source.displayLang,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (item.selected) {
            IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                Icon(Icons.Rounded.KeyboardArrowUp, stringResource(MR.strings.migrate_move_up))
            }
            IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(MR.strings.migrate_move_down))
            }
        } else {
            Spacer(Modifier.height(48.dp))
        }
    }
}
