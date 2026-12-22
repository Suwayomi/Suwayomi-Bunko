/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.components

import dev.bunko.ui.base.screenEdges
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.ui.util.fastForEach
import dev.bunko.uicore.components.EmptyScreen
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.model.Source
import dev.bunko.i18n.MR
import dev.bunko.ui.base.navigation.ActionItem
import androidx.activity.compose.BackHandler
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.sources.browse.filter.FilterCountBadge
import dev.bunko.ui.sources.browse.filter.SourceFiltersSheet
import dev.bunko.ui.sources.browse.filter.model.SourceFiltersView
import dev.bunko.ui.sources.components.SourceFilterChip
import dev.bunko.ui.library.components.LibrarySkeleton
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import dev.bunko.ui.base.res
import dev.bunko.ui.sources.browse.SourceActions
import dev.bunko.ui.sources.browse.SourceFilterState
import dev.bunko.ui.sources.browse.SourceLayout
import dev.bunko.ui.sources.browse.SourceListing
import dev.bunko.ui.sources.browse.SourceSearch

@Composable
fun SourceScreenContent(
    source: Source,
    layout: SourceLayout,
    listing: SourceListing,
    search: SourceSearch,
    filters: SourceFilterState,
    actions: SourceActions,
    onMangaLongClick: (Manga) -> Unit,
) {
    BackHandler {
        actions.back()
    }

    BackHandler(filters.showing) {
        actions.setShowingFilters(false)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.windowInsetsPadding(
            WindowInsets.screenEdges,
        ),
        topBar = {
            Toolbar(
                source.name,
                closable = true,
                onClose = actions::back,
                searchText = search.query,
                search = actions::search,
                searchSubmit = actions::submitSearch,
                actions = {
                    getActionItems(
                        isConfigurable = source.isConfigurable,
                        onSourceSettingsClick = { actions.openSettings(source.id) },
                    )
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                SourceChipsRow(
                    isLatest = search.isLatest,
                    isSearching = search.isSearching,
                    showLatestButton = source.supportsLatest,
                    showFilterButton = filters.buttonShown,
                    showingFilters = filters.showing,
                    activeFilters = filters.activeCount,
                    displayMode = layout.displayMode,
                    setMode = actions::setMode,
                    setShowingFilters = actions::setShowingFilters,
                    onSelectDisplayMode = actions::selectDisplayMode,
                )
                Box(Modifier.weight(1f)) {
                    MangaTable(
                        displayMode = layout.displayMode,
                        gridColumns = layout.gridColumns,
                        gridSize = layout.gridSize,
                        mangas = listing.mangas,
                        isLoading = listing.loading,
                        hasNextPage = listing.hasNextPage,
                        pageFailed = listing.pageFailed,
                        onLoadNextPage = actions::loadNextPage,
                        onRetry = actions::retry,
                        onMangaClick = actions::openManga,
                        onMangaLongClick = onMangaLongClick,
                    )
                }
            }
        }
    }

    if (filters.showing) {
        ModalBottomSheet(
            onDismissRequest = { actions.setShowingFilters(false) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentWindowInsets = { WindowInsets.statusBars },
        ) {
            SourceFiltersSheet(filters = filters.filters, onApply = actions::applyFilters, onReset = actions::resetFilters)
        }
    }
}

@Composable
private fun SourceChipsRow(
    isLatest: Boolean,
    isSearching: Boolean,
    showLatestButton: Boolean,
    showFilterButton: Boolean,
    showingFilters: Boolean,
    activeFilters: Int,
    displayMode: DisplayMode,
    setMode: (Boolean) -> Unit,
    setShowingFilters: (Boolean) -> Unit,
    onSelectDisplayMode: (DisplayMode) -> Unit,
) {
    Column {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SourceFilterChip(
                    text = stringResource(MR.strings.popular),
                    selected = !isLatest && !isSearching,
                    onClick = { setMode(false) },
                    icon = Icons.Rounded.Favorite,
                )
                if (showLatestButton) {
                    SourceFilterChip(
                        text = stringResource(MR.strings.move_to_latest),
                        selected = isLatest && !isSearching,
                        onClick = { setMode(true) },
                        icon = Icons.Rounded.NewReleases,
                    )
                }
                if (showFilterButton && !isLatest) {
                    SourceFilterChip(
                        text = stringResource(MR.strings.action_filter),
                        selected = showingFilters || activeFilters > 0,
                        onClick = { setShowingFilters(true) },
                        icon = Icons.Rounded.FilterList,
                        trailing = if (activeFilters > 0) {
                            { FilterCountBadge(activeFilters) }
                        } else {
                            null
                        },
                    )
                }
            }
            DisplayModeMenu(displayMode, onSelectDisplayMode)
        }
        HorizontalDivider()
    }
}

@Composable
private fun DisplayModeMenu(
    displayMode: DisplayMode,
    onSelectDisplayMode: (DisplayMode) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                if (displayMode == DisplayMode.List) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                contentDescription = stringResource(MR.strings.display_mode),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DisplayMode.entries.fastForEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.res)) },
                    onClick = {
                        onSelectDisplayMode(mode)
                        open = false
                    },
                    leadingIcon = { RadioButton(selected = mode == displayMode, onClick = null) },
                )
            }
        }
    }
}

@Composable
private fun MangaTable(
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    mangas: ImmutableList<Manga>,
    isLoading: Boolean,
    hasNextPage: Boolean,
    pageFailed: Boolean,
    onLoadNextPage: () -> Unit,
    onRetry: () -> Unit,
    onMangaClick: (Long) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
) {
    val phase = when {
        isLoading -> TablePhase.Loading
        mangas.isEmpty() && hasNextPage -> TablePhase.Failed
        mangas.isEmpty() -> TablePhase.Empty
        else -> TablePhase.Loaded
    }
    LoadStateCrossfade(phase, contentKey = { it }) { current ->
        MangaTablePhase(
            current,
            displayMode,
            gridColumns,
            gridSize,
            mangas,
            hasNextPage,
            pageFailed,
            onLoadNextPage,
            onRetry,
            onMangaClick,
            onMangaLongClick,
        )
    }
}

private enum class TablePhase { Loading, Failed, Empty, Loaded }

@Composable
private fun MangaTablePhase(
    phase: TablePhase,
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    mangas: ImmutableList<Manga>,
    hasNextPage: Boolean,
    pageFailed: Boolean,
    onLoadNextPage: () -> Unit,
    onRetry: () -> Unit,
    onMangaClick: (Long) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
) {
    when {
        phase == TablePhase.Loading -> LibrarySkeleton(
            displayMode,
            gridColumns,
            gridSize,
            contentPadding = sourceGridContentPadding(),
        )
        phase == TablePhase.Failed -> ErrorScreen(stringResource(MR.strings.error_generic), retry = onRetry)
        phase == TablePhase.Empty -> EmptyScreen(
            message = stringResource(MR.strings.no_results_found),
            icon = Icons.Rounded.SearchOff,
            actionLabel = stringResource(MR.strings.action_retry),
            onAction = onRetry,
        )
        else -> SourceMangaItems(
            mangas = mangas,
            displayMode = displayMode,
            gridColumns = gridColumns,
            gridSize = gridSize,
            onClickManga = onMangaClick,
            onLongClickManga = onMangaLongClick,
            footer = if (hasNextPage) {
                @Composable { SourcePageFooter(mangas.size, pageFailed, onLoadNextPage) }
            } else {
                null
            },
        )
    }
}

@Composable
private fun getActionItems(
    isConfigurable: Boolean,
    onSourceSettingsClick: () -> Unit,
): ImmutableList<ActionItem> =
    if (isConfigurable) {
        persistentListOf(
            ActionItem(
                name = stringResource(MR.strings.location_settings),
                icon = Icons.Rounded.Settings,
                doAction = onSourceSettingsClick,
            ),
        )
    } else {
        persistentListOf()
    }
