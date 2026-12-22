/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.viewer

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.bunko.domain.reader.model.Direction
import dev.bunko.ui.reader.model.MoveTo
import dev.bunko.ui.reader.model.PageMove
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderItem
import dev.bunko.ui.reader.model.ReaderPage
import dev.bunko.uicore.components.HorizontalScrollbar
import dev.bunko.uicore.components.VerticalScrollbar
import dev.bunko.uicore.components.rememberScrollbarAdapter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapLatest
import kotlin.math.abs

@Composable
fun ContinuousReader(
    modifier: Modifier,
    pages: ImmutableList<ReaderItem>,
    direction: Direction,
    maxSize: Int,
    padding: Int,
    initialPage: ReaderItem?,
    initialPageOffset: Int,
    loadingModifier: Modifier,
    pageContentScale: ContentScale,
    pageMoves: SharedFlow<PageMove>,
    retry: (ReaderPage) -> Unit,
    progress: (ReaderItem) -> Unit,
    updateLastPageReadOffset: (Int) -> Unit,
    requestPreloadChapter: (ReaderChapter) -> Unit,
    autoScroll: Boolean,
    autoScrollSpeed: Int,
) {
    BoxWithConstraints(modifier then Modifier.fillMaxSize()) {
        val initialIndex = remember { pages.indexOf(initialPage).coerceAtLeast(1) }
        val state = remember { LazyListState(initialIndex) }
        LaunchedEffect(state) {
            val page = pages.getOrNull(initialIndex) as? ReaderPage
            if (page != null && initialPageOffset > 0) state.offsetOnceDecoded(page, initialPageOffset)
        }
        val laidOut = remember { arrayOf(pages) }
        SideEffect {
            if (laidOut[0] !== pages) state.keepPlace(laidOut[0], pages)
            laidOut[0] = pages
        }
        val density = LocalDensity.current
        val currentPages by rememberUpdatedState(pages)
        val pageStep by rememberUpdatedState(with(density) { maxHeight.toPx() } * PAGE_STEP)
        LaunchedEffect(state, pageMoves) {
            pageMoves
                .mapLatest { pageMove ->
                    when (pageMove) {
                        is PageMove.Direction -> when (pageMove.moveTo) {
                            MoveTo.Previous -> state.animateScrollBy(-pageStep)
                            MoveTo.Next -> state.animateScrollBy(pageStep)
                        }

                        is PageMove.Page -> {
                            val pageNumber = currentPages.indexOf(pageMove.page)
                            if (pageNumber > -1) state.animateScrollToItem(pageNumber)
                        }
                    }
                }
                .launchIn(this)
        }
        if (autoScroll && direction.isVertical) {
            val pxPerSecond = with(density) { autoScrollSpeed.dp.toPx() }
            LaunchedEffect(pxPerSecond) { state.autoScroll(pxPerSecond) }
        }
        val currentProgress by rememberUpdatedState(progress)
        val currentUpdateOffset by rememberUpdatedState(updateLastPageReadOffset)
        DisposableEffect(Unit) {
            onDispose {
                currentUpdateOffset(state.progressItemOffset())
            }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { currentUpdateOffset(state.progressItemOffset()) }
        LaunchedEffect(state) {
            var reported: ReaderItem? = null
            snapshotFlow { state.layoutInfo }.collect { info ->
                val last = currentPages.getOrNull(info.visibleItemsInfo.lastOrNull()?.index ?: return@collect) ?: return@collect
                if (last != reported) {
                    reported = last
                    currentProgress(last)
                }
            }
        }

        val imageModifier = if (maxSize != 0) {
            when (direction.isVertical) {
                true -> Modifier.width(maxSize.dp)
                false -> Modifier.height(maxSize.dp)
            }
        } else {
            when (pageContentScale) {
                ContentScale.FillWidth -> Modifier.fillMaxWidth()
                ContentScale.FillHeight -> Modifier.fillMaxHeight()
                else -> Modifier
            }
        }
        val contentPadding = when (direction) {
            Direction.Right -> PaddingValues(end = padding.dp)
            Direction.Left -> PaddingValues(start = padding.dp)
            Direction.Up -> PaddingValues(top = padding.dp)
            Direction.Down -> PaddingValues(bottom = padding.dp)
        }

        val content: LazyListScope.() -> Unit = {
            items(
                modifier = (if (direction.isVertical) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()).padding(contentPadding),
                pages = pages,
                imageModifier = imageModifier,
                loadingModifier = loadingModifier,
                pageContentScale = pageContentScale,
                retry = retry,
                requestPreloadChapter = requestPreloadChapter,
            )
        }
        if (direction.isVertical) {
            LazyColumn(
                state = state,
                reverseLayout = direction == Direction.Up,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
            VerticalScrollbar(
                modifier = Modifier.align(Alignment.CenterEnd)
                    .fillMaxHeight(),
                adapter = rememberScrollbarAdapter(state),
                reverseLayout = direction == Direction.Up,
            )
        } else {
            LazyRow(
                state = state,
                reverseLayout = direction == Direction.Left,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxHeight(),
                content = content,
            )
            HorizontalScrollbar(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                adapter = rememberScrollbarAdapter(state),
                reverseLayout = direction == Direction.Left,
            )
        }
    }
}

private suspend fun LazyListState.offsetOnceDecoded(
    page: ReaderPage,
    offset: Int,
) {
    page.bitmapInfo.first { it != null }
    withFrameNanos { }
    withFrameNanos { }
    val first = layoutInfo.visibleItemsInfo.firstOrNull() ?: return
    if (first.key == readerItemKey(page) && firstVisibleItemScrollOffset == 0) scrollToItem(first.index, offset)
}

private fun LazyListState.keepPlace(
    before: List<ReaderItem>,
    after: List<ReaderItem>,
) {
    val key = readerItemKey(before.getOrNull(firstVisibleItemIndex) ?: return)
    val index = after.indexOfFirst { readerItemKey(it) == key }
    if (index >= 0 && abs(index - firstVisibleItemIndex) >= KEY_LOOKUP_REACH) requestScrollToItem(index, firstVisibleItemScrollOffset)
}

private fun LazyListState.progressItemOffset(): Int {
    val item = layoutInfo.visibleItemsInfo.lastOrNull() ?: return 0
    return (layoutInfo.viewportStartOffset - item.offset).coerceAtLeast(0)
}

private suspend fun LazyListState.autoScroll(pxPerSecond: Float) {
    while (true) {
        try {
            scroll {
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val consumed = scrollBy(pxPerSecond * (now - last) / 1_000_000_000F)
                    last = now
                    if (consumed == 0F && !canScrollForward) return@scroll
                }
            }
            snapshotFlow { canScrollForward }.first { it }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
        withFrameNanos { }
        snapshotFlow { isScrollInProgress }.first { !it }
    }
}

private fun LazyListScope.items(
    modifier: Modifier,
    pages: ImmutableList<ReaderItem>,
    imageModifier: Modifier,
    loadingModifier: Modifier,
    pageContentScale: ContentScale,
    retry: (ReaderPage) -> Unit,
    requestPreloadChapter: (ReaderChapter) -> Unit,
) {
    items(pages, key = ::readerItemKey, contentType = ::readerItemType) { item ->
        val content = @Composable {
            ReaderItemContent(
                item = item,
                imageModifier = imageModifier,
                loadingModifier = (item as? ReaderPage)?.drawnSize(imageModifier, pageContentScale) ?: loadingModifier,
                contentScale = pageContentScale,
                retry = retry,
                requestPreloadChapter = requestPreloadChapter,
            )
        }
        if (item is ReaderPage) Box(modifier, contentAlignment = Alignment.Center) { content() } else content()
    }
}

@Composable
private fun ReaderPage.drawnSize(
    imageModifier: Modifier,
    contentScale: ContentScale,
): Modifier? {
    val size = bitmapInfo.collectAsStateWithLifecycle().value?.size ?: return null
    if (contentScale != ContentScale.FillWidth && contentScale != ContentScale.FillHeight) return null
    return imageModifier.aspectRatio(size.width.toFloat() / size.height, matchHeightConstraintsFirst = contentScale == ContentScale.FillHeight)
}

private const val PAGE_STEP = 0.8F

private const val KEY_LOOKUP_REACH = 100
