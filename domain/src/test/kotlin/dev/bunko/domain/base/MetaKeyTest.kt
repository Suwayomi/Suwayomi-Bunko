/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MetaKeyTest {
    @Test
    fun keysAreTheTextsBothAppsRead() {
        assertEquals(
            mapOf(
                MetaKey.ReaderMode to "@@bunkoReaderMode",
                MetaKey.Orientation to "@@bunkoOrientation",
                MetaKey.ChapterOptions to "@@bunkoChapterOptions",
                MetaKey.PageOffset to "@@bunkoPageOffset",
                MetaKey.HistoryHiddenAt to "@@bunkoHistoryHiddenAt",
                MetaKey.HistoryClearedAt to "@@bunkoHistoryClearedAt",
            ),
            MetaKey.entries.associateWith { it.key },
        )
    }

    @Test
    fun valuesAreLookedUpByKey() {
        val values = MetaValues.of(listOf("@@bunkoPageOffset" to "3", "someoneElse" to "x")) { it }
        assertEquals("3", values[MetaKey.PageOffset])
        assertNull(values[MetaKey.ReaderMode])
    }
}
