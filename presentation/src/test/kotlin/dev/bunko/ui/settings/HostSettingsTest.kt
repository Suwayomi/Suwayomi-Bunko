/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.domain.settings.model.SetSettingsInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostSettingsTest {
    @Test
    fun `the table writes the server fields it always wrote, in screen order`() {
        assertEquals(
            listOf(
                "ip", "port", "extensionRepos", "socksProxyEnabled", "socksProxyHost", "socksProxyPort", "socksProxyUsername",
                "socksProxyPassword", "socksProxyVersion", "globalUpdateInterval", "updateMangas", "excludeCompleted",
                "excludeUnreadChapters", "excludeNotStarted", "maxSourcesInParallel", "downloadAsCbz", "autoDownloadNewChapters",
                "autoDownloadNewChaptersLimit", "excludeEntryWithUnreadChapters", "debugLogsEnabled", "systemTrayEnabled",
                "initialOpenInBrowserEnabled", "backupInterval", "backupTTL", "backupTime", "authMode", "authUsername",
                "authPassword", "flareSolverrEnabled", "flareSolverrUrl", "flareSolverrTimeout", "flareSolverrSessionName",
                "flareSolverrSessionTtl",
            ),
            HOST_SETTINGS.map { it.field },
        )
    }

    @Test
    fun `each row sets exactly the field it names`() {
        HOST_SETTINGS.forEach { row ->
            val input = when (row) {
                is HostSetting.Toggle -> row.write(true)
                is HostSetting.Entry -> row.write("x")
                is HostSetting.Whole -> row.write(row.range.first)
                is HostSetting.Hours -> row.write(0.0)
                is HostSetting.Choice<*> -> row.writeFirst()
                is HostSetting.Repos -> row.write(emptyList())
                is HostSetting.BackupTime -> row.write("00:00")
            }
            assertEquals(listOf(row.field), input.setFields(), row.field)
        }
    }

    @Test
    fun `numbers keep to the server's ranges`() {
        val port = HOST_SETTINGS.whole("port")
        assertEquals(4567, port.parse(" 4567 "))
        assertNull(port.parse("0"))
        assertNull(port.parse("65536"))
        assertNull(port.parse("45x"))
        val parallel = HOST_SETTINGS.whole("maxSourcesInParallel")
        assertEquals(20, parallel.parse("20"))
        assertNull(parallel.parse("21"))
        assertNull(parallel.parse("0"))
        val backups = HOST_SETTINGS.whole("backupInterval")
        assertEquals(0, backups.parse("0"))
        assertNull(backups.parse("-1"))
        assertEquals(Int.MAX_VALUE, backups.parse(Int.MAX_VALUE.toString()))
    }

    @Test
    fun `the update interval is off or at least six hours`() {
        val interval = HOST_SETTINGS.single { it.field == "globalUpdateInterval" } as HostSetting.Hours
        assertEquals(0.0, interval.parse("0"))
        assertEquals(6.0, interval.parse("6"))
        assertEquals(12.5, interval.parse("12.5"))
        assertNull(interval.parse("5.99"))
        assertNull(interval.parse("0.005"))
        assertNull(interval.parse("-6"))
        assertNull(interval.parse("NaN"))
        assertNull(interval.parse("Infinity"))
    }

    private fun List<HostSetting>.whole(field: String) = single { it.field == field } as HostSetting.Whole

    @Suppress("UNCHECKED_CAST")
    private fun HostSetting.Choice<*>.writeFirst(): SetSettingsInput = (this as HostSetting.Choice<Any?>).write(values.first())

    private fun SetSettingsInput.setFields(): List<String> =
        SetSettingsInput::class.java.declaredFields
            .filter { field -> field.isAccessible = true; field.get(this) != null }
            .map { it.name }
}
