/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.settings

import dev.bunko.domain.source.model.sourcepreference.ListSourcePreference
import dev.bunko.ui.sources.settings.model.SourceSettingsView
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceSettingsViewTest {
    private fun list(
        currentValue: String?,
        default: String?,
    ) = SourceSettingsView(
        0,
        ListSourcePreference(
            position = 0,
            key = "quality",
            title = "Quality",
            summary = "Now: %s",
            visible = true,
            enabled = true,
            currentValue = currentValue,
            default = default,
            entries = listOf("Low", "High"),
            entryValues = listOf("low", "high"),
        ),
    ) as SourceSettingsView.List

    @Test
    fun aListedValueShowsItsEntry() {
        assertEquals("Now: High", list("high", "low").summary)
    }

    @Test
    fun anUnlistedValueShowsItself() {
        assertEquals("Now: medium", list("medium", "low").summary)
    }

    @Test
    fun theZeroFallbackDoesNotThrow() {
        assertEquals("Now: 0", list(null, null).summary)
    }

    @Test
    fun theStateStartsFromTheCurrentValueAndUpdates() {
        val view = list("low", "high")
        assertEquals("low", view.state.value)
        view.updateState("high")
        assertEquals("high", view.changedProps().currentValue)
        assertEquals("Now: High", view.summary)
    }
}
