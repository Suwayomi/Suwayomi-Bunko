/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.manga.model.Manga
import dev.bunko.uicore.components.bottomBars
import dev.bunko.uicore.components.VerticalScrollbar
import dev.bunko.uicore.components.rememberScrollbarAdapter
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class LibraryBadges(
    val unread: Boolean,
    val downloaded: Boolean,
    val language: Boolean,
    val local: Boolean,
)

fun libraryGridCells(
    gridColumns: Int,
    gridSize: Int,
): GridCells = if (gridColumns < 1) GridCells.Adaptive(gridSize.dp) else GridCells.Fixed(gridColumns)

@Composable
fun LibraryMangaGrid(
    library: ImmutableList<Manga>,
    gridColumns: Int,
    gridSize: Int,
    item: @Composable LazyGridItemScope.(Manga) -> Unit,
) {
    Box {
        val state = rememberLazyGridState()
        LazyVerticalGrid(
            columns = libraryGridCells(gridColumns, gridSize),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = libraryGridContentPadding(),
            verticalArrangement = Arrangement.spacedBy(LibraryGridSpacing),
            horizontalArrangement = Arrangement.spacedBy(LibraryGridSpacing),
        ) {
            items(library, key = { it.id }, contentType = { "manga" }) { item(it) }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(state),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsPadding(WindowInsets.bottomBars),
        )
    }
}

@Composable
fun LibraryMangaColumn(
    library: ImmutableList<Manga>,
    item: @Composable LazyItemScope.(Manga) -> Unit,
) {
    Box {
        val state = rememberLazyListState()
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = WindowInsets.bottomBars.asPaddingValues(),
        ) {
            items(library, key = { it.id }, contentType = { "manga" }) { item(it) }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(state),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsPadding(WindowInsets.bottomBars),
        )
    }
}

@Composable
internal fun LibraryItems(
    items: ImmutableList<Manga>,
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    selection: Set<Long>,
    onClickManga: (Long) -> Unit,
    onLongClickManga: (Long) -> Unit,
    badges: LibraryBadges,
) {
    when (displayMode) {
        DisplayMode.CompactGrid -> {
            val titleLook = rememberCoverTitleLook()
            LibraryMangaGrid(items, gridColumns, gridSize) { manga ->
                LibraryMangaCompactGridItem(
                    modifier = Modifier.animateItem().libraryMangaClickable(
                        { onClickManga(manga.id) },
                        { onLongClickManga(manga.id) },
                        clipShape = LibraryCoverShape,
                    ),
                    manga = manga,
                    titleLook = titleLook,
                    selected = manga.id in selection,
                    badges = badges,
                )
            }
        }

        DisplayMode.ComfortableGrid -> LibraryMangaGrid(items, gridColumns, gridSize) { manga ->
            LibraryMangaComfortableGridItem(
                modifier = Modifier.animateItem().libraryMangaClickable({ onClickManga(manga.id) }, { onLongClickManga(manga.id) }),
                manga = manga,
                selected = manga.id in selection,
                badges = badges,
            )
        }

        DisplayMode.CoverOnlyGrid -> LibraryMangaGrid(items, gridColumns, gridSize) { manga ->
            LibraryMangaCoverOnlyGridItem(
                modifier = Modifier.animateItem().libraryMangaClickable(
                    { onClickManga(manga.id) },
                    { onLongClickManga(manga.id) },
                    clipShape = LibraryCoverShape,
                ),
                manga = manga,
                selected = manga.id in selection,
                badges = badges,
            )
        }

        DisplayMode.List -> LibraryMangaColumn(items) { manga ->
            LibraryMangaListItem(
                modifier = Modifier.animateItem().libraryMangaClickable({ onClickManga(manga.id) }, { onLongClickManga(manga.id) }),
                manga = manga,
                selected = manga.id in selection,
                badges = badges,
            )
        }
    }
}
