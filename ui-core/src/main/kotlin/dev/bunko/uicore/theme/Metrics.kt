/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

const val DISABLED_ALPHA = 0.38f

object BunkoShapes {
    val Badge = RoundedCornerShape(4.dp)

    val Small = RoundedCornerShape(6.dp)

    val Cover = RoundedCornerShape(8.dp)

    val Icon = RoundedCornerShape(10.dp)

    val Tile = RoundedCornerShape(12.dp)

    val Control = RoundedCornerShape(14.dp)

    val Card = RoundedCornerShape(16.dp)

    val Banner = RoundedCornerShape(20.dp)

    val Bar = RoundedCornerShape(24.dp)

    val Pill = RoundedCornerShape(50)
}

object BunkoMetrics {
    val RowGutter = 16.dp

    val SheetGutter = 24.dp

    val RowHeight = 56.dp
    val TwoLineRowHeight = 72.dp

    val ChoiceRowHeight = 48.dp

    val RowIcon = 24.dp
    val RowIconGap = 16.dp

    val SheetIconGap = 24.dp

    val DialogListMaxHeight = 420.dp
}
