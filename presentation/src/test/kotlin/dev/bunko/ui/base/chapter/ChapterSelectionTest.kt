/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.chapter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChapterSelectionTest {
    private val visible = (1L..10L).toList()

    @Test
    fun aLongPressSelectsTheRunFromTheLastPick() {
        val selection = ChapterSelection()
        selection.select(3)
        selection.extendTo(6, visible)
        assertEquals(listOf(3L, 4L, 5L, 6L), selection.ids.value.toList())
        selection.extendTo(1, visible)
        assertEquals(listOf(3L, 4L, 5L, 6L, 1L, 2L), selection.ids.value.toList())
    }

    @Test
    fun aLongPressWithNothingPickedSelectsOne() {
        val selection = ChapterSelection()
        selection.extendTo(4, visible)
        assertEquals(setOf(4L), selection.ids.value)
    }

    @Test
    fun selectingTwiceKeepsOneEntry() {
        val selection = ChapterSelection()
        selection.select(2)
        selection.select(2)
        assertEquals(listOf(2L), selection.ids.value.toList())
    }

    @Test
    fun invertAndUnselect() {
        val selection = ChapterSelection()
        selection.selectAll(visible.take(3))
        selection.unselect(2)
        assertEquals(setOf(1L, 3L), selection.ids.value)
        selection.invert(visible.take(5))
        assertEquals(listOf(2L, 4L, 5L), selection.ids.value.toList())
        selection.clear()
        assertTrue(selection.ids.value.isEmpty())
    }
}
