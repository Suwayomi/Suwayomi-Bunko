/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.formats

import dev.bunko.ui.settings.ServerAddress
import dev.bunko.ui.settings.formatBackupTime
import dev.bunko.ui.settings.parseBackupTime
import kotlinx.datetime.LocalTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredFormatsTest {
    @Test
    fun `backup time`() {
        assertEquals(LocalTime(4, 30), parseBackupTime("04:30"))
        assertEquals(LocalTime(23, 59), parseBackupTime(" 23:59 "))
        listOf("", "24:00", "12:60", "4", "a:b", "1:2:3").forEach { assertEquals(LocalTime(0, 0), parseBackupTime(it), it) }
        assertEquals("04:05", formatBackupTime(LocalTime(4, 5)))
    }

    @Test
    fun `server port`() {
        fun port(text: String) = ServerAddress("localhost", text, "", "").portNumber
        assertEquals(0, port(""))
        assertEquals(0, port("  "))
        assertEquals(4567, port(" 4567 "))
        assertEquals(65535, port("65535"))
        listOf("0", "65536", "-1", "port").forEach { assertNull(port(it), it) }
    }
}
