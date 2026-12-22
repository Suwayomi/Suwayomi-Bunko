/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.budget

import org.junit.Test
import kotlin.test.assertEquals

class BudgetTest {
    private val mib = 1L shl 20

    @Test
    fun `every cap is a share of one budget`() {
        assertEquals(16 * mib, BUDGET)
        assertEquals(listOf(64 * mib, 256 * mib, 32 * mib, 8 * mib), listOf(MAX_PAGE_BYTES, MAX_BACKUP_BYTES, MAX_IMAGE_BYTES, APOLLO_MEMORY_CACHE_BYTES))
    }
}
