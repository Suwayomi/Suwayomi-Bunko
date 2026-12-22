/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToolbarFadeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aFadingBarRedrawsWithoutRecomposingItsCaller() {
        val fraction = mutableFloatStateOf(0f)
        var callerPasses = 0
        compose.setContent {
            SideEffect { callerPasses++ }
            Box {
                Toolbar(
                    name = "Title",
                    navigator = null,
                    containerColor = Color.Red,
                    fadeIn = remember { { fraction.floatValue } },
                )
            }
        }
        compose.waitForIdle()
        val barPixel = {
            compose.runOnIdle {
                val view = compose.activity.findViewById<View>(android.R.id.content)
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                Color(bitmap.getPixel(view.width / 2, 2))
            }
        }
        assertEquals(0f, barPixel().alpha)
        for (step in listOf(0.25f, 0.5f, 0.75f, 1f)) {
            fraction.floatValue = step
            compose.waitForIdle()
            val drawn = barPixel()
            assertTrue(abs(drawn.alpha - step) < 0.01f && drawn.red > 0.99f, "at $step the bar drew $drawn")
        }
        assertEquals(1, callerPasses)
    }
}
