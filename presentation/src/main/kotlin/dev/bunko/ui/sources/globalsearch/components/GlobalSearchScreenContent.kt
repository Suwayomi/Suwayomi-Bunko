/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.globalsearch.components

import dev.bunko.ui.base.screenEdges
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.source.model.Source
import dev.bunko.i18n.MR
import dev.bunko.ui.base.navigation.Toolbar
import dev.bunko.ui.library.components.libraryCoverFrame
import dev.bunko.ui.library.components.libraryMangaClickable
import dev.bunko.uicore.components.bottomBars
import dev.bunko.ui.sources.browse.components.InLibraryCoverAlpha
import dev.bunko.ui.sources.browse.components.SourceMangaBadges
import dev.bunko.ui.sources.components.SourceFilterChip
import dev.bunko.ui.sources.globalsearch.GlobalSearchViewModel.Search
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.components.SkeletonBlock
import dev.bunko.uicore.components.SkeletonHost
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.image.ImageLoaderImage
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap

private val CoverCardWidth = 112.dp

@Composable
fun GlobalSearchScreenContent(
    sources: ImmutableList<Source>,
    isLoading: Boolean,
    results: ImmutableMap<Long, Search>,
    query: String,
    pinnedOnly: Boolean,
    setPinnedOnly: (Boolean) -> Unit,
    setQuery: (String) -> Unit,
    submitSearch: (String) -> Unit,
    onSourceClick: (Source) -> Unit,
    onMangaClick: (Manga) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
    title: String = stringResource(MR.strings.location_global_search),
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        modifier = Modifier.windowInsetsPadding(
            WindowInsets.screenEdges,
        ),
        topBar = {
            Toolbar(
                name = title,
                searchText = query,
                search = setQuery,
                searchSubmit = { submitSearch(query) },
                closeSearchOnBack = false,
            )
        },
    ) { padding ->
        val ordered = remember(sources, results) {
            sources.filter { results[it.id] is Search.Success } +
                sources.filter { results[it.id] == null } +
                sources.filter { results[it.id] is Search.Failure || results[it.id] == Search.Empty }
        }
        val listState = rememberLazyListState()
        val atTop by remember {
            derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
        }
        val shownOrder = remember { ShownOrder() }
        SideEffect {
            if (shownOrder.sources != ordered) {
                shownOrder.sources = ordered
                if (atTop) listState.requestScrollToItem(0)
            }
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            GlobalSearchFilterChips(pinnedOnly, setPinnedOnly)
            if (pinnedOnly && !isLoading && sources.isEmpty()) {
                EmptyScreen(
                    message = stringResource(MR.strings.global_search_no_pinned),
                    icon = Icons.Rounded.PushPin,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = WindowInsets.bottomBars.asPaddingValues(),
                ) {
                    items(ordered, key = { it.id }, contentType = { "source" }) {
                        GlobalSearchItem(
                            source = it,
                            search = results[it.id] ?: Search.Searching,
                            onSourceClick = onSourceClick,
                            onMangaClick = onMangaClick,
                            onMangaLongClick = onMangaLongClick,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchFilterChips(
    pinnedOnly: Boolean,
    setPinnedOnly: (Boolean) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SourceFilterChip(
            text = stringResource(MR.strings.all),
            selected = !pinnedOnly,
            onClick = { setPinnedOnly(false) },
            icon = Icons.Rounded.Extension,
        )
        SourceFilterChip(
            text = stringResource(MR.strings.pinned),
            selected = pinnedOnly,
            onClick = { setPinnedOnly(true) },
            icon = Icons.Rounded.PushPin,
        )
    }
}

@Composable
fun GlobalSearchItem(
    source: Source,
    search: Search,
    onSourceClick: (Source) -> Unit,
    onMangaClick: (Manga) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(bottom = 8.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable { onSourceClick(source) }
                .padding(vertical = 10.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ImageLoaderImage(
                data = source,
                contentDescription = source.displayName,
                modifier = Modifier.size(32.dp).clip(MaterialTheme.shapes.small),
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
                if (source.lang != Source.LOCAL_SOURCE_LANG) {
                    Text(
                        source.displayLang,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                stringResource(MR.strings.action_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LoadStateCrossfade(search) { current ->
            GlobalSearchResults(current, onMangaClick, onMangaLongClick)
        }
    }
}

@Composable
private fun GlobalSearchResults(
    search: Search,
    onMangaClick: (Manga) -> Unit,
    onMangaLongClick: (Manga) -> Unit,
) {
    when (search) {
        is Search.Failure -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchNote(Icons.Rounded.ErrorOutline, stringResource(search.message))
        }

        Search.Empty -> Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchNote(Icons.Rounded.SearchOff, stringResource(MR.strings.no_results_found))
        }

        Search.Searching -> GlobalSearchSkeleton()

        is Search.Success -> LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(search.mangaList, key = { it.id }, contentType = { "manga" }) { manga ->
                GlobalSearchMangaItem(
                    manga,
                    onClick = { onMangaClick(manga) },
                    onLongClick = { onMangaLongClick(manga) },
                )
            }
        }
    }
}

@Composable
private fun GlobalSearchSkeleton() {
    SkeletonHost(fadeOut = false) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(4) {
                Column(Modifier.width(CoverCardWidth)) {
                    SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(mangaAspectRatio), MaterialTheme.shapes.small)
                    Column(
                        Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SkeletonBlock(Modifier.fillMaxWidth(0.9f).height(12.dp))
                        SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchMangaItem(
    manga: Manga,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        Modifier.width(CoverCardWidth)
            .libraryMangaClickable(onClick, onLongClick, clipShape = MaterialTheme.shapes.small),
    ) {
        Box {
            ImageLoaderImage(
                manga,
                contentDescription = manga.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(mangaAspectRatio)
                    .libraryCoverFrame()
                    .alpha(if (manga.inLibrary) InLibraryCoverAlpha else 1f),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
            )
            SourceMangaBadges(
                inLibrary = manga.inLibrary,
                modifier = Modifier.padding(4.dp),
            )
        }
        Text(
            text = manga.title,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class ShownOrder(
    var sources: List<Source>? = null,
)

@Composable
private fun SearchNote(
    icon: ImageVector,
    text: String,
) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
