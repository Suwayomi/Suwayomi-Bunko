/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class RelativeDateTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun headingFor(
        date: LocalDate,
        format: String,
    ): String {
        var shown = ""
        compose.setContent {
            CompositionLocalProvider(LocalDateFormat provides format) {
                shown = relativeDate(date)
            }
        }
        compose.waitForIdle()
        return shown
    }

    @Test
    fun anExplicitFormatIsFollowed() {
        assertEquals("2020-01-02", headingFor(LocalDate(2020, 1, 2), "yyyy-MM-dd"))
    }

    @Test
    fun theDefaultNamesTheWeekday() {
        val heading = headingFor(LocalDate(2020, 1, 2), "")
        assertTrue(heading.startsWith("Thu") && "2020" in heading, heading)
    }

    @Test
    fun yesterdayKeepsItsName() {
        assertEquals("Yesterday", headingFor(today().minus(DatePeriod(days = 1)), "yyyy-MM-dd"))
    }
}
