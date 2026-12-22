/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category

import dev.bunko.domain.category.interactor.withoutDefault
import dev.bunko.domain.category.model.Category
import kotlin.test.Test
import kotlin.test.assertEquals

class WithoutDefaultTest {
    @Test
    fun `only the server's own default category goes, whatever the names`() {
        val server = Category(Category.DEFAULT_ID, 0, "Default", default = true)
        val named = Category(4, 1, "default", default = false)
        val other = Category(5, 2, "Reading", default = false)

        assertEquals(listOf(named, other), listOf(server, named, other).withoutDefault())
    }

    @Test
    fun `the id tells the server's own category, not the default flag`() {
        val server = Category(Category.DEFAULT_ID, 0, "Default", default = false)
        val flagged = Category(4, 1, "Reading", default = true)

        assertEquals(listOf(flagged), listOf(server, flagged).withoutDefault())
    }
}
