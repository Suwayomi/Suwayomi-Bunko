/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.filter

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-mdpi")
class SourceFiltersSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private fun node(text: String) = rule.onNodeWithText(text)

    private fun click(vararg texts: String) = texts.forEach { node(it).performClick() }

    @Test
    fun `reset shows the default choices again at once`() {
        val answers = ArrayDeque(listOf(CompletableDeferred(everyFilter()), CompletableDeferred()))
        val viewModel = sourceFiltersViewModel { answers.removeFirst().await() }
        rule.setContent {
            MaterialTheme {
                SourceFiltersSheet(viewModel.filters.collectAsState().value, onApply = {}, onReset = viewModel::resetFilters)
            }
        }

        node("Author").performTextReplacement("Sora")
        click("Completed", "Colour", "Type", "Manga", "Order", "Date", "Genres", "Drama")
        node("Tag").performTextReplacement("cats")

        node("Author").assert(hasText("Sora"))
        node("Completed").assertIsSelected()
        node("Colour").assertIsSelected()
        node("Type").assert(hasText("Manga"))
        node("Order").assert(hasText("1"))
        node("Genres").assert(hasText("2"))
        node("Drama").assertIsSelected()
        node("Tag").assert(hasText("cats"))

        click("Reset")

        node("Author").assert(hasText("Anyone"))
        node("Completed").assertIsNotSelected()
        node("Colour").assertIsNotSelected()
        node("Type").assert(hasText("Any"))
        node("Order").assert(!hasText("1"))
        node("Genres").assert(!hasText("2"))
        node("Drama").assertIsNotSelected()
        node("Tag").assert(!hasText("cats"))
    }
}
