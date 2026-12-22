/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.domain.library.service.LibraryPreferences.Companion.GRID_COLUMNS
import dev.bunko.domain.library.service.LibraryPreferences.Companion.GRID_SIZE
import kotlin.test.Test
import kotlin.test.assertEquals

class GridSliderTest {
    private fun IntProgression.stops(): List<Float> {
        val steps = sliderSteps()
        val range = sliderRange()
        return (0..steps + 1).map { range.start + (range.endInclusive - range.start) * it / (steps + 1) }
    }

    @Test
    fun everyColumnCountIsAStop() {
        assertEquals(9, GRID_COLUMNS.sliderSteps())
        assertEquals(GRID_COLUMNS.toList(), GRID_COLUMNS.stops().map { GRID_COLUMNS.nearest(it) })
    }

    @Test
    fun everyGridSizeIsAStop() {
        assertEquals(20, GRID_SIZE.sliderSteps())
        assertEquals(GRID_SIZE.toList(), GRID_SIZE.stops().map { GRID_SIZE.nearest(it) })
        assertEquals(true, 190 in GRID_SIZE.stops().map { GRID_SIZE.nearest(it) })
    }

    @Test
    fun nearestRoundsToAStepAndStaysInRange() {
        assertEquals(5, GRID_COLUMNS.nearest(4.6f))
        assertEquals(190, GRID_SIZE.nearest(194.9f))
        assertEquals(200, GRID_SIZE.nearest(195.1f))
        assertEquals(90, GRID_SIZE.nearest(10f))
        assertEquals(300, GRID_SIZE.nearest(1000f))
    }
}
