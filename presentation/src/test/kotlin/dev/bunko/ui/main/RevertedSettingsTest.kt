/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main

import dev.bunko.domain.migration.model.StoredSetting
import dev.bunko.i18n.MR
import dev.bunko.ui.main.components.place
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RevertedSettingsTest {
    @Test
    fun `every setting a step may reset has its own place`() {
        StoredSetting.entries.forEach { setting ->
            assertTrue(setting.place().size >= 2, "$setting needs a screen and a label")
        }
        assertEquals(StoredSetting.entries.size, StoredSetting.entries.map { it.place() }.toSet().size)
    }

    @Test
    fun `places read from screen to setting`() {
        assertEquals(
            listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_downloaded),
            StoredSetting.LibraryFilterDownloaded.place(),
        )
        assertEquals(listOf(MR.strings.settings_reader, MR.strings.direction), StoredSetting.ReaderModeDirection.place())
    }
}
