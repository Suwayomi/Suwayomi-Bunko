/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import kotlin.time.Duration.Companion.seconds

object BunkoMotion {
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val SHORT_MS = 90
    const val MEDIUM_MS = 200
    const val LONG_MS = 300

    const val ZOOM_MS = 250

    val ZoomEasing: Easing = FastOutSlowInEasing

    const val FADE_MS = 150

    const val ACCENT_MS = 350

    const val SKELETON_SWEEP_MS = 1_100
    const val SKELETON_PAUSE_MS = 250

    const val SKELETON_REVEAL_MS = 220
    const val SKELETON_REVEAL_DELAY_MS = 150

    val CONFIRM_WINDOW = 1.seconds

    val PressSpring: SpringSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 1_400f)

    val ReleaseSpring: SpringSpec<Float> = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
}
