/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.ui.reader.model.Navigation

@Immutable
class ViewerNavigation(
    layout: List<Region>,
    invertMode: TappingInvertMode,
) {
    data class Rect(
        val xRange: IntRange,
        val yRange: IntRange,
    ) {
        private val right get() = xRange.last
        private val left get() = xRange.first
        private val bottom get() = yRange.last
        private val top get() = yRange.first

        constructor(left: Int, top: Int, right: Int, bottom: Int) :
            this(left..right, top..bottom)

        operator fun contains(offset: IntOffset): Boolean {
            val (x, y) = offset
            return x in xRange && y in yRange
        }

        fun invert(invertMode: TappingInvertMode): Rect {
            val horizontal = invertMode.shouldInvertHorizontal
            val vertical = invertMode.shouldInvertVertical
            return when {
                horizontal && vertical -> Rect(100 - this.right, 100 - this.bottom, 100 - this.left, 100 - this.top)
                vertical -> Rect(this.left, 100 - this.bottom, this.right, 100 - this.top)
                horizontal -> Rect(100 - this.right, this.top, 100 - this.left, this.bottom)
                else -> this
            }
        }
    }

    data class Region(
        val rect: Rect,
        val type: Navigation,
    ) {
        fun invert(invertMode: TappingInvertMode): Region =
            if (invertMode == TappingInvertMode.NONE) this else copy(rect = rect.invert(invertMode))
    }

    val regions: List<Region> = layout.map { it.invert(invertMode) }

    fun getAction(
        pos: Offset,
        layoutSize: Size,
    ): Navigation {
        val realX = pos.x / (layoutSize.width * 0.01F)
        val realY = pos.y / (layoutSize.height * 0.01F)
        val realPos = IntOffset(realX.toInt(), realY.toInt())
        return regions.find { realPos in it.rect }?.type ?: Navigation.MENU
    }

    companion object {
        fun of(
            mode: NavigationMode,
            invertMode: TappingInvertMode,
        ): ViewerNavigation? = mode.layout()?.let { ViewerNavigation(it, invertMode) }

        private fun NavigationMode.layout(): List<Region>? =
            when (this) {
                NavigationMode.Disabled -> null
                NavigationMode.RightAndLeftNavigation -> RIGHT_AND_LEFT
                NavigationMode.KindlishNavigation -> KINDLISH
                NavigationMode.LNavigation -> L_SHAPED
                NavigationMode.EdgeNavigation -> EDGE
            }

        private val RIGHT_AND_LEFT = listOf(
            Region(Rect(0, 0, 33, 100), Navigation.LEFT),
            Region(Rect(66, 0, 100, 100), Navigation.RIGHT),
        )

        private val KINDLISH = listOf(
            Region(Rect(33, 33, 100, 100), Navigation.NEXT),
            Region(Rect(0, 33, 33, 100), Navigation.PREV),
        )

        private val L_SHAPED = listOf(
            Region(Rect(0, 34, 33, 66), Navigation.PREV),
            Region(Rect(0, 0, 100, 33), Navigation.PREV),
            Region(Rect(67, 34, 100, 66), Navigation.NEXT),
            Region(Rect(0, 67, 100, 100), Navigation.NEXT),
        )

        private val EDGE = listOf(
            Region(Rect(0, 0, 33, 100), Navigation.NEXT),
            Region(Rect(33, 66, 66, 100), Navigation.PREV),
            Region(Rect(66, 0, 100, 100), Navigation.NEXT),
        )
    }
}
