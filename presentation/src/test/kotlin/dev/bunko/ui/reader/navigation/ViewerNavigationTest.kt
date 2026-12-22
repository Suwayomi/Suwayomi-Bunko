/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.ui.reader.model.Navigation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ViewerNavigationTest {
    private val size = Size(1000F, 2000F)

    private fun ViewerNavigation.at(
        x: Float,
        y: Float,
    ) = getAction(Offset(x * size.width, y * size.height), size)

    @Test
    fun disabledHasNoRegions() {
        assertNull(ViewerNavigation.of(NavigationMode.Disabled, TappingInvertMode.NONE))
    }

    @Test
    fun rightAndLeftSplitsTheWidth() {
        val navigation = ViewerNavigation.of(NavigationMode.RightAndLeftNavigation, TappingInvertMode.NONE)!!
        assertEquals(Navigation.LEFT, navigation.at(0.1F, 0.5F))
        assertEquals(Navigation.MENU, navigation.at(0.5F, 0.5F))
        assertEquals(Navigation.RIGHT, navigation.at(0.9F, 0.5F))
    }

    @Test
    fun aHorizontalInversionSwapsTheSides() {
        val navigation = ViewerNavigation.of(NavigationMode.RightAndLeftNavigation, TappingInvertMode.HORIZONTAL)!!
        assertEquals(Navigation.RIGHT, navigation.at(0.1F, 0.5F))
        assertEquals(Navigation.LEFT, navigation.at(0.9F, 0.5F))
    }

    @Test
    fun aVerticalInversionMovesTheLShape() {
        val plain = ViewerNavigation.of(NavigationMode.LNavigation, TappingInvertMode.NONE)!!
        val inverted = ViewerNavigation.of(NavigationMode.LNavigation, TappingInvertMode.VERTICAL)!!
        assertEquals(Navigation.PREV, plain.at(0.5F, 0.1F))
        assertEquals(Navigation.NEXT, plain.at(0.5F, 0.9F))
        assertEquals(Navigation.NEXT, inverted.at(0.5F, 0.1F))
        assertEquals(Navigation.PREV, inverted.at(0.5F, 0.9F))
    }

    @Test
    fun bothInversionsTurnEdgeNavigationUpsideDown() {
        val navigation = ViewerNavigation.of(NavigationMode.EdgeNavigation, TappingInvertMode.BOTH)!!
        assertEquals(Navigation.PREV, navigation.at(0.5F, 0.1F))
        assertEquals(Navigation.MENU, navigation.at(0.5F, 0.9F))
        assertEquals(Navigation.NEXT, navigation.at(0.1F, 0.5F))
    }
}
