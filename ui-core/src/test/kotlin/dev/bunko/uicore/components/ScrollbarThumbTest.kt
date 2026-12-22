/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.components

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ScrollbarThumbTest {
    private val track = 1000f

    @Test
    fun `content that fits shows no thumb`() {
        assertFalse(thumbOf(scrolled = 0f, viewport = 500f, content = 500f, track = track).shown)
        assertFalse(thumbOf(scrolled = 0f, viewport = 0f, content = 500f, track = track).shown)
    }

    @Test
    fun `the thumb is the viewport's share of the content`() {
        val thumb = thumbOf(scrolled = 250f, viewport = 500f, content = 2000f, track = track)
        assertEquals(125f, thumb.start)
        assertEquals(250f, thumb.size)
    }

    @Test
    fun `a grid's stride counts the spacing between lines`() {
        val thumb = grid(firstLine = 2, firstOffset = -20, lastLine = 6, lastOffset = -20 + 4 * 108, size = 100, spacing = 8, lanes = 3, items = 30)
        val content = 108f * 10
        assertEquals((108f * 2 + 20) / content * track, thumb.start, 0.01f)
        assertEquals(500f / content * track, thumb.size, 0.01f)
    }

    @Test
    fun `the lane count comes from the grid, not a guess at its cells`() {
        val three = grid(firstLine = 0, firstOffset = 0, lastLine = 4, lastOffset = 400, size = 100, spacing = 0, lanes = 3, items = 30)
        val five = grid(firstLine = 0, firstOffset = 0, lastLine = 4, lastOffset = 400, size = 100, spacing = 0, lanes = 5, items = 30)
        assertEquals(500f / 1000 * track, three.size, 0.01f)
        assertEquals(500f / 600 * track, five.size, 0.01f)
    }

    @Test
    fun `one visible line measures its own size and spacing`() {
        val thumb = grid(firstLine = 3, firstOffset = 0, lastLine = 3, lastOffset = 0, size = 400, spacing = 10, lanes = 2, items = 20, viewport = 300f)
        val content = 410f * 10
        assertEquals(410f * 3 / content * track, thumb.start, 0.01f)
        assertEquals(300f / content * track, thumb.size, 0.01f)
    }

    @Test
    fun `a last line part filled still counts`() {
        val thumb = grid(firstLine = 0, firstOffset = 0, lastLine = 4, lastOffset = 400, size = 100, spacing = 0, lanes = 3, items = 31)
        assertEquals(500f / 1100 * track, thumb.size, 0.01f)
    }

    @Test
    fun `items not yet placed in a line hide the thumb`() {
        assertFalse(grid(firstLine = -1, firstOffset = 0, lastLine = 4, lastOffset = 400, size = 100, spacing = 0, lanes = 3, items = 30).shown)
        assertFalse(grid(firstLine = 0, firstOffset = 0, lastLine = -1, lastOffset = 400, size = 100, spacing = 0, lanes = 3, items = 30).shown)
        assertFalse(grid(firstLine = 0, firstOffset = 0, lastLine = 0, lastOffset = 0, size = 100, spacing = 0, lanes = 3, items = 0).shown)
    }

    private fun grid(
        firstLine: Int,
        firstOffset: Int,
        lastLine: Int,
        lastOffset: Int,
        size: Int,
        spacing: Int,
        lanes: Int,
        items: Int,
        viewport: Float = 500f,
    ) = gridThumb(firstLine, firstOffset, size, lastLine, lastOffset, spacing, lanes, items, viewport, track)
}
