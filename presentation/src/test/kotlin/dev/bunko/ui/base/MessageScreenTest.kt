/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.bunko.uicore.components.EmptyScreen
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LocalBottomNavHeight
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-mdpi")
class MessageScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val message = "The server can't be reached. ".repeat(12).trim()

    private fun show(content: @Composable () -> Unit) =
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalBottomNavHeight provides 80.dp, content = content)
            }
        }

    @Test
    fun `an empty screen is centered above the bottom bar`() {
        show { EmptyScreen("Nothing here") }
        val screen = rule.onRoot().getBoundsInRoot()
        val text = rule.onNodeWithText("Nothing here").getBoundsInRoot()
        assertTrue(abs(((text.top + text.bottom) - (screen.bottom - 80.dp)).value) <= 1f, "$text in $screen")
        assertTrue(abs(((text.left + text.right) - screen.right).value) <= 1f, "$text in $screen")
    }

    @Test
    fun `a long error keeps clear of the edges and the bottom bar`() {
        show { ErrorScreen(message, retry = {}) }
        val screen = rule.onRoot().getBoundsInRoot()
        val text = rule.onNodeWithText(message).getBoundsInRoot()
        assertTrue(text.left >= 32.dp && text.right <= screen.right - 32.dp, "$text in $screen")
        assertTrue(text.top > 0.dp && text.bottom < screen.bottom - 80.dp, "$text in $screen")
    }
}
