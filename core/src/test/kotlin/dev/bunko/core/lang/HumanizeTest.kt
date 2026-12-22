/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class HumanizeTest {
    private fun Long.text() = bytesIntoHumanReadable(Locale.ROOT)

    @Test
    fun `bytes are counted in SI units, kB lowercase`() {
        assertEquals("0 B", 0L.text())
        assertEquals("999 B", 999L.text())
        assertEquals("1.0 kB", 1000L.text())
        assertEquals("512 kB", 512_000L.text())
        assertEquals("24 MB", 24_000_000L.text())
        assertEquals("3.0 TB", 3_000_000_000_000L.text())
    }

    @Test
    fun `sizes are rounded, not cut, with a decimal below ten`() {
        assertEquals("1.9 GB", 1_949_999_999L.text())
        assertEquals("2.0 GB", 1_999_999_999L.text())
        assertEquals("15 MB", 14_600_000L.text())
        assertEquals("1.0 MB", 999_600L.text())
        assertEquals("10 kB", 9_960L.text())
    }

    @Test
    fun `a negative count keeps its sign`() {
        assertEquals("-1.5 kB", (-1500L).text())
        assertEquals("-9.2 EB", Long.MIN_VALUE.text())
    }

    @Test
    fun `the decimal follows the locale`() {
        assertEquals("1,9 GB", 1_900_000_000L.bytesIntoHumanReadable(Locale.GERMANY))
    }
}
