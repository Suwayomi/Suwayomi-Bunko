/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThemeIdsTest {
    private val stored =
        listOf(
            1 to true, 3 to false,
            31 to true, 32 to false, 33 to true, 34 to false, 35 to true, 36 to false, 37 to true, 38 to false,
            39 to true, 40 to false, 41 to true, 42 to false, 43 to true, 44 to false, 45 to true, 46 to false,
        )

    @Test
    fun `stored ids keep their brightness`() {
        stored.forEach { (id, isLight) ->
            assertTrue(isKnownTheme(id, isLight, dynamicSupported = false), "theme $id")
            assertFalse(isKnownTheme(id, !isLight, dynamicSupported = false), "theme $id on the other side")
        }
        assertEquals(100, DYNAMIC_THEME_ID)
    }

    @Test
    fun `ids are unique`() {
        assertEquals(themes.size, themes.map { it.id }.toSet().size)
        assertFalse(themes.any { it.id == 0 || it.id == DYNAMIC_THEME_ID })
    }

    @Test
    fun `unknown ids are dropped, 0 and dynamic are kept`() {
        assertTrue(isKnownTheme(0, true, dynamicSupported = false))
        assertTrue(isKnownTheme(DYNAMIC_THEME_ID, false, dynamicSupported = true))
        assertFalse(isKnownTheme(DYNAMIC_THEME_ID, false, dynamicSupported = false))
        assertFalse(isKnownTheme(2, true, dynamicSupported = true))
        assertFalse(isKnownTheme(999, false, dynamicSupported = true))
    }

    @Test
    fun aPickNamesBothVersionsOfTheSamePreset() {
        for (theme in themes) {
            val (light, dark) = bothVersions(theme.id)
            val l = themes.single { it.id == light }
            val d = themes.single { it.id == dark }
            assertTrue(l.isLight && !d.isLight && l.key == theme.key && d.key == theme.key, theme.key)
        }
        assertEquals(DYNAMIC_THEME_ID to DYNAMIC_THEME_ID, bothVersions(DYNAMIC_THEME_ID))
    }
}
