/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.library.components.LibraryCoverShape
import dev.bunko.ui.library.components.libraryGridCells
import dev.bunko.ui.library.components.libraryMangaClickable
import dev.bunko.ui.library.components.rememberCoverTitleLook
import dev.bunko.uicore.components.bottomBars
import dev.bunko.uicore.components.VerticalScrollbar
import dev.bunko.uicore.components.rememberScrollbarAdapter
import kotlinx.collections.immutable.ImmutableList

private val SourceGridGap = 8.dp

@Composable
fun sourceGridContentPadding(): PaddingValues =
    WindowInsets.bottomBars.add(WindowInsets(left = SourceGridGap, top = SourceGridGap, right = SourceGridGap, bottom = SourceGridGap)).asPaddingValues()

@Composable
fun SourceMangaGrid(
    mangas: ImmutableList<Manga>,
    gridColumns: Int,
    gridSize: Int,
    footer: (@Composable () -> Unit)?,
    item: @Composable LazyGridItemScope.(Manga) -> Unit,
) {
    Box {
        val state = rememberLazyGridState()
        LazyVerticalGrid(
            columns = libraryGridCells(gridColumns, gridSize),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = sourceGridContentPadding(),
            verticalArrangement = Arrangement.spacedBy(SourceGridGap),
            horizontalArrangement = Arrangement.spacedBy(SourceGridGap),
        ) {
            items(mangas, key = { it.id }, contentType = { "manga" }) { item(it) }
            if (footer != null) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "footer") { footer() }
            }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(state),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsPadding(WindowInsets.bottomBars),
        )
    }
}

@Composable
fun SourceMangaColumn(
    mangas: ImmutableList<Manga>,
    footer: (@Composable () -> Unit)?,
    item: @Composable LazyItemScope.(Manga) -> Unit,
) {
    Box {
        val state = rememberLazyListState()
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = WindowInsets.bottomBars.asPaddingValues(),
        ) {
            items(mangas, key = { it.id }, contentType = { "manga" }) { item(it) }
            if (footer != null) {
                item(contentType = "footer") { footer() }
            }
        }
        VerticalScrollbar(
            rememberScrollbarAdapter(state),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsPadding(WindowInsets.bottomBars),
        )
    }
}

@Composable
internal fun SourceMangaItems(
    mangas: ImmutableList<Manga>,
    displayMode: DisplayMode,
    gridColumns: Int,
    gridSize: Int,
    onClickManga: (Long) -> Unit,
    onLongClickManga: (Manga) -> Unit,
    footer: (@Composable () -> Unit)?,
) {
    when (displayMode) {
        DisplayMode.List -> SourceMangaColumn(mangas, footer) { manga ->
            SourceMangaListItem(
                modifier = Modifier.animateItem().libraryMangaClickable({ onClickManga(manga.id) }, { onLongClickManga(manga) }),
                manga = manga,
            )
        }

        DisplayMode.ComfortableGrid -> SourceMangaGrid(mangas, gridColumns, gridSize, footer) { manga ->
            SourceMangaComfortableGridItem(
                modifier = Modifier.animateItem().libraryMangaClickable(
                    { onClickManga(manga.id) },
                    { onLongClickManga(manga) },
                    clipShape = MaterialTheme.shapes.medium,
                ),
                manga = manga,
            )
        }

        DisplayMode.CompactGrid, DisplayMode.CoverOnlyGrid -> {
            val titleLook = rememberCoverTitleLook()
            SourceMangaGrid(mangas, gridColumns, gridSize, footer) { manga ->
                SourceMangaCompactGridItem(
                    modifier = Modifier.animateItem().libraryMangaClickable(
                        { onClickManga(manga.id) },
                        { onLongClickManga(manga) },
                        clipShape = LibraryCoverShape,
                    ),
                    manga = manga,
                    titleLook = titleLook,
                    showTitle = displayMode != DisplayMode.CoverOnlyGrid,
                )
            }
        }
    }
}
