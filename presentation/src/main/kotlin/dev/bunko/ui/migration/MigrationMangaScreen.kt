/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SwapHoriz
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
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.schedule.quietDays
import dev.bunko.i18n.MR
import dev.bunko.ui.base.navigation.Action
import dev.bunko.ui.base.navigation.ActionItem
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.base.navigation.ToolbarDefault
import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.userMessage
import dev.bunko.ui.viewModel
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.components.SkeletonList
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.components.selectedBackground
import dev.bunko.uicore.image.ImageLoaderImage
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.time.Clock

class MigrationMangaScreen(
    private val sourceId: Long,
    private val sourceName: String?,
) : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { migrationLibraryViewModel() }
        val navigator = LocalNavigator.currentOrThrow
        val state = vm.state.collectAsState().value
        LaunchedEffect(vm) { vm.start() }
        val manga = (state as? MigrationLibraryState.Loaded)?.mangaFor(sourceId).orEmpty()
        var selection by remember { mutableStateOf(emptySet<Long>()) }
        val selecting = selection.isNotEmpty()
        BackHandler(selecting) { selection = emptySet() }

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.statusBars.add(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
            ),
            topBar = {
                Column {
                    Toolbar(
                        name = if (selecting) selection.size.toString() else sourceName ?: stringResource(MR.strings.migrate_unknown_source, sourceId.toString()),
                        isActionMode = selecting,
                        closable = selecting || navigator.size > 1,
                        onClose = { if (selecting) selection = emptySet() else navigator.pop() },
                        closeIcon = if (selecting) Icons.Rounded.Close else ToolbarDefault,
                        actions = {
                            migrationActions(
                                selecting = selecting,
                                enabled = manga.isNotEmpty(),
                                migrate = {
                                    val ids = if (selecting) manga.map { it.id }.filter { it in selection } else manga.map { it.id }
                                    selection = emptySet()
                                    navigator push MigrationConfigScreen(ids)
                                },
                            )
                        },
                    )
                    if (sourceName == null && !selecting) {
                        SourceMissingLabel(
                            stringResource(MR.strings.migrate_not_installed),
                            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        )
                    }
                }
            },
        ) { padding ->
            LoadStateCrossfade(state, Modifier.padding(padding)) { current ->
                when (current) {
                    MigrationLibraryState.Loading -> SkeletonList(coverHeight = 64.dp, lines = 1)

                    is MigrationLibraryState.Failed -> ErrorScreen(stringResource(current.error.userMessage), retry = vm::load)

                    is MigrationLibraryState.Loaded -> {
                        val entries = current.mangaFor(sourceId)
                        if (entries.isEmpty()) {
                            EmptyScreen(stringResource(MR.strings.migrate_empty), icon = Icons.Rounded.SwapHoriz)
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues(),
                            ) {
                                items(entries, key = { it.id }, contentType = { "manga" }) {
                                    val toggle = { selection = if (it.id in selection) selection - it.id else selection + it.id }
                                    MigrationMangaItem(
                                        manga = it,
                                        selected = it.id in selection,
                                        onClick = { if (selecting) toggle() else navigator push MigrationSearchScreen(it.id, it.title) },
                                        onLongClick = toggle,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MigrationMangaItem(
    manga: Manga,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .selectedBackground(selected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ImageLoaderImage(
            manga,
            contentDescription = manga.title,
            modifier = Modifier.height(64.dp).aspectRatio(mangaAspectRatio).clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                manga.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val quietDays = remember(manga) { manga.quietDays(manga.latestUploadAt, Clock.System.now().toEpochMilliseconds()) }
            if (quietDays != null) {
                Text(
                    stringResource(MR.strings.schedule_stalled, quietDays),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

@Composable
private fun migrationActions(
    selecting: Boolean,
    enabled: Boolean,
    migrate: () -> Unit,
): ImmutableList<Action> =
    persistentListOf(
        ActionItem(
            name = stringResource(if (selecting) MR.strings.migrate_selected else MR.strings.migrate_all),
            icon = Icons.Rounded.SwapHoriz,
            enabled = enabled,
            doAction = migrate,
        ),
    )

private fun MigrationLibraryState.Loaded.mangaFor(sourceId: Long) = sources.find { it.sourceId == sourceId }?.manga.orEmpty()
