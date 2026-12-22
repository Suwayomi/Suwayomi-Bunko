/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackupProgressTest {
    @Test
    fun restoreWithNothingToRestoreIsZeroNotNaN() {
        assertEquals(0f, restoreProgress(0, 0))
        assertEquals(0f, restoreProgress(3, 0))
        assertEquals(0f, restoreProgress(3, -1))
    }

    @Test
    fun restoreStaysBelowDoneUntilTheMeta() {
        assertEquals(0.5f, restoreProgress(5, 10))
        assertEquals(0.99f, restoreProgress(10, 10))
        assertEquals(0.99f, restoreProgress(12, 10))
        assertEquals(0f, restoreProgress(-1, 10))
    }

    @Test
    fun exportWithAnUnknownOrEmptySizeIsIndeterminate() {
        assertNull(downloadProgress(1000, null))
        assertNull(downloadProgress(1000, 0))
        assertNull(downloadProgress(0, -1))
    }

    @Test
    fun exportWithAKnownSize() {
        assertEquals(0.25f, downloadProgress(250, 1000))
        assertEquals(0.99f, downloadProgress(1000, 1000))
        assertEquals(0f, downloadProgress(0, 1000))
    }
}
