/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.rounded.SearchOff
import dev.bunko.ui.util.compose.rememberLastKept
import dev.bunko.i18n.MR
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.resources.stringResource
import dev.bunko.ui.base.userMessage
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import dev.bunko.uicore.theme.BunkoMotion
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.ui.library.CategoryState
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import kotlinx.collections.immutable.ImmutableList

@Composable
fun LibraryPager(
    pagerState: PagerState,
    categories: ImmutableList<Category>,
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    getLibraryForPage: @Composable (Long) -> State<CategoryState>,
    selection: Set<Long>,
    onClickManga: (Long) -> Unit,
    onLongClickManga: (Long) -> Unit,
    badges: LibraryBadges,
    onGlobalSearch: (() -> Unit)?,
) {
    if (categories.isEmpty()) return

    HorizontalPager(state = pagerState, key = { categories[it].id }) { page ->
        val state = getLibraryForPage(categories[page].id).value
        val content: @Composable (CategoryState) -> Unit = { library ->
            when (library) {
                CategoryState.Loading -> LibrarySkeleton(displayMode, gridColumns, gridSize)

                is CategoryState.Failed -> ErrorScreen(stringResource(library.e.userMessage))

                is CategoryState.Loaded -> LibraryLoadedPage(
                    library = library,
                    displayMode = displayMode,
                    gridColumns = gridColumns,
                    gridSize = gridSize,
                    selection = selection,
                    onClickManga = onClickManga,
                    onLongClickManga = onLongClickManga,
                    badges = badges,
                    onGlobalSearch = onGlobalSearch,
                )
            }
        }
        val mountedLoaded = remember { state is CategoryState.Loaded }
        if (mountedLoaded) content(state) else LoadStateCrossfade(state, content = content)
    }
}

@Composable
private fun LibraryLoadedPage(
    library: CategoryState.Loaded,
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    selection: Set<Long>,
    onClickManga: (Long) -> Unit,
    onLongClickManga: (Long) -> Unit,
    badges: LibraryBadges,
    onGlobalSearch: (() -> Unit)?,
) {
    val current by library.items.collectAsStateWithLifecycle()
    val shown = rememberLastKept(current) { it.isNotEmpty() }
    val empty = current.isEmpty()
    val emptyAlpha = animateFloatAsState(
        targetValue = if (empty) 1f else 0f,
        animationSpec = tween(BunkoMotion.MEDIUM_MS),
        label = "libraryEmpty",
    )
    val emptyNow by rememberUpdatedState(empty)
    val showGrid by remember { derivedStateOf { !emptyNow || emptyAlpha.value < 1f } }
    val showEmpty by remember { derivedStateOf { emptyNow || emptyAlpha.value > 0f } }
    Box {
        if (showGrid) {
            Box(Modifier.graphicsLayer { alpha = 1f - emptyAlpha.value }) {
                LibraryItems(
                    items = shown,
                    displayMode = displayMode,
                    gridColumns = gridColumns,
                    gridSize = gridSize,
                    selection = selection,
                    onClickManga = onClickManga,
                    onLongClickManga = onLongClickManga,
                    badges = badges,
                )
            }
        }
        if (showEmpty) {
            Box(Modifier.graphicsLayer { alpha = emptyAlpha.value }) {
                val nothingInCategory = library.unfilteredItems.collectAsStateWithLifecycle().value.isEmpty()
                if (nothingInCategory) {
                    EmptyScreen(stringResource(MR.strings.library_empty), icon = Icons.Outlined.CollectionsBookmark)
                } else {
                    EmptyScreen(
                        message = stringResource(MR.strings.library_no_matches),
                        icon = Icons.Rounded.SearchOff,
                        actionLabel = onGlobalSearch?.let { stringResource(MR.strings.action_search_globally) },
                        onAction = onGlobalSearch,
                    )
                }
            }
        }
    }
}
