/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */


package dev.bunko.uicore.components

import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import androidx.compose.ui.util.packFloats
import androidx.compose.ui.util.unpackFloat1
import androidx.compose.ui.util.unpackFloat2
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Stable
sealed interface ScrollbarAdapter {
    val isScrollInProgress: Boolean

    fun thumb(track: Float): Thumb
}

@JvmInline
value class Thumb internal constructor(
    private val packed: Long,
) {
    val start: Float get() = unpackFloat1(packed)
    val size: Float get() = unpackFloat2(packed)
    val shown: Boolean get() = size > 0f

    companion object {
        val Hidden = Thumb(packFloats(0f, 0f))
    }
}

internal fun thumbOf(
    scrolled: Float,
    viewport: Float,
    content: Float,
    track: Float,
): Thumb =
    if (content <= viewport || viewport <= 0f) {
        Thumb.Hidden
    } else {
        Thumb(packFloats(scrolled / content * track, viewport / content * track))
    }

private class ScrollStateAdapter(
    private val state: ScrollState,
) : ScrollbarAdapter {
    override val isScrollInProgress get() = state.isScrollInProgress

    override fun thumb(track: Float) = thumbOf(state.value.toFloat(), track, track + state.maxValue, track)
}

private class LazyListAdapter(
    private val state: LazyListState,
) : ScrollbarAdapter {
    override val isScrollInProgress get() = state.isScrollInProgress

    override fun thumb(track: Float): Thumb {
        val info = state.layoutInfo
        val items = info.visibleItemsInfo
        if (items.isEmpty()) return Thumb.Hidden
        val stride = items.fastSumBy { it.size }.toFloat() / items.size + info.mainAxisItemSpacing
        val first = items.first()
        return thumbOf(
            scrolled = stride * first.index - first.offset,
            viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat(),
            content = stride * info.totalItemsCount,
            track = track,
        )
    }
}

private class LazyGridAdapter(
    private val state: LazyGridState,
) : ScrollbarAdapter {
    override val isScrollInProgress get() = state.isScrollInProgress

    override fun thumb(track: Float) = gridThumb(state.layoutInfo, track)
}

internal fun gridThumb(
    info: LazyGridLayoutInfo,
    track: Float,
): Thumb {
    val items = info.visibleItemsInfo
    if (items.isEmpty()) return Thumb.Hidden
    val vertical = info.orientation == Orientation.Vertical
    val first = items.first()
    val last = items.last()
    return gridThumb(
        firstLine = first.line(vertical),
        firstOffset = first.mainOffset(vertical),
        firstSize = first.mainSize(vertical),
        lastLine = last.line(vertical),
        lastOffset = last.mainOffset(vertical),
        spacing = info.mainAxisItemSpacing,
        lanes = info.maxSpan,
        items = info.totalItemsCount,
        viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat(),
        track = track,
    )
}

internal fun gridThumb(
    firstLine: Int,
    firstOffset: Int,
    firstSize: Int,
    lastLine: Int,
    lastOffset: Int,
    spacing: Int,
    lanes: Int,
    items: Int,
    viewport: Float,
    track: Float,
): Thumb {
    if (firstLine < 0 || lastLine < 0 || items <= 0) return Thumb.Hidden
    val stride = if (lastLine > firstLine) {
        (lastOffset - firstOffset).toFloat() / (lastLine - firstLine)
    } else {
        (firstSize + spacing).toFloat()
    }
    val perLine = lanes.coerceAtLeast(1)
    val lines = (items + perLine - 1) / perLine
    return thumbOf(
        scrolled = stride * firstLine - firstOffset,
        viewport = viewport,
        content = stride * lines,
        track = track,
    )
}

private fun LazyGridItemInfo.line(vertical: Boolean) = if (vertical) row else column

private fun LazyGridItemInfo.mainOffset(vertical: Boolean) = if (vertical) offset.y else offset.x

private fun LazyGridItemInfo.mainSize(vertical: Boolean) = if (vertical) size.height else size.width

@Composable
fun VerticalScrollbar(
    adapter: ScrollbarAdapter,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
) = Scrollbar(adapter, Orientation.Vertical, modifier, reverseLayout)

@Composable
fun HorizontalScrollbar(
    adapter: ScrollbarAdapter,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
) = Scrollbar(adapter, Orientation.Horizontal, modifier, reverseLayout)

@Composable
private fun Scrollbar(
    adapter: ScrollbarAdapter,
    orientation: Orientation,
    modifier: Modifier,
    reverseLayout: Boolean,
) {
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    Box(modifier.fillMaxSize() then ScrollbarElement(adapter, orientation, reverseLayout, color))
}

@Composable
fun rememberScrollbarAdapter(scrollState: ScrollState): ScrollbarAdapter = remember(scrollState) { ScrollStateAdapter(scrollState) }

@Composable
fun rememberScrollbarAdapter(scrollState: LazyListState): ScrollbarAdapter = remember(scrollState) { LazyListAdapter(scrollState) }

@Composable
fun rememberScrollbarAdapter(scrollState: LazyGridState): ScrollbarAdapter = remember(scrollState) { LazyGridAdapter(scrollState) }

private data class ScrollbarElement(
    val adapter: ScrollbarAdapter,
    val orientation: Orientation,
    val reverseScrolling: Boolean,
    val color: Color,
) : ModifierNodeElement<ScrollbarNode>() {
    override fun create() = ScrollbarNode(adapter, orientation, reverseScrolling, color)

    override fun update(node: ScrollbarNode) = node.update(adapter, orientation, reverseScrolling, color)
}

private class ScrollbarNode(
    private var adapter: ScrollbarAdapter,
    private var orientation: Orientation,
    private var reverseScrolling: Boolean,
    private var color: Color,
) : Modifier.Node(),
    DrawModifierNode {
    private val alpha = Animatable(0f)
    private var fader: Job? = null

    override fun onAttach() = follow()

    override fun onDetach() {
        fader = null
    }

    private fun follow() {
        if (!isAttached) return
        fader?.cancel()
        fader = coroutineScope.launch {
            snapshotFlow { adapter.isScrollInProgress }.collectLatest { scrolling ->
                if (scrolling) {
                    alpha.snapTo(1f)
                } else {
                    delay(ViewConfiguration.getScrollDefaultDelay().toLong())
                    alpha.animateTo(0f, tween(ViewConfiguration.getScrollBarFadeDuration()))
                }
            }
        }
    }

    fun update(
        adapter: ScrollbarAdapter,
        orientation: Orientation,
        reverseScrolling: Boolean,
        color: Color,
    ) {
        this.orientation = orientation
        this.reverseScrolling = reverseScrolling
        this.color = color
        if (this.adapter !== adapter) {
            this.adapter = adapter
            follow()
        }
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val alpha = alpha.value
        if (alpha == 0f) return
        val vertical = orientation == Orientation.Vertical
        val track = if (vertical) size.height else size.width
        val thumb = adapter.thumb(track)
        if (!thumb.shown) return
        val ltr = layoutDirection == LayoutDirection.Ltr
        val reverse = if (vertical) reverseScrolling else reverseScrolling == ltr
        val start = if (reverse) track - thumb.start - thumb.size else thumb.start
        val thickness = Thickness.toPx()
        drawRect(
            color = color,
            topLeft = if (vertical) Offset(if (ltr) size.width - thickness else 0f, start) else Offset(start, size.height - thickness),
            size = if (vertical) Size(thickness, thumb.size) else Size(thumb.size, thickness),
            alpha = alpha,
        )
    }
}

private val Thickness = 4.dp
