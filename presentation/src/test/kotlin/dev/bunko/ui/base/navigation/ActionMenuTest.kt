/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.navigation

import kotlinx.collections.immutable.toImmutableList
import org.junit.Test
import kotlin.test.assertEquals

class ActionMenuTest {
    private fun item(
        name: String,
        mode: OverflowMode = OverflowMode.IF_NECESSARY,
    ) = ActionItem(name, overflowMode = mode) {}

    private fun split(
        numIcons: Int,
        vararg items: ActionItem,
    ): Pair<List<String>, List<String>> =
        separateIntoIconAndOverflow(items.toList().toImmutableList(), numIcons)
            .let { (icons, overflow) -> icons.map { it.name } to overflow.map { it.name } }

    @Test
    fun `everything fits`() {
        assertEquals(listOf("a", "b") to emptyList(), split(3, item("a"), item("b")))
    }

    @Test
    fun `the overflow button takes one icon slot`() {
        assertEquals(listOf("a", "b") to listOf("c", "d"), split(3, item("a"), item("b"), item("c"), item("d")))
    }

    @Test
    fun `modes are honoured`() {
        val result = split(
            3,
            item("never", OverflowMode.NEVER_OVERFLOW),
            item("maybe"),
            item("always", OverflowMode.ALWAYS_OVERFLOW),
            item("hidden", OverflowMode.NOT_SHOWN),
            item("late", OverflowMode.NEVER_OVERFLOW),
        )
        assertEquals(listOf("never", "late") to listOf("maybe", "always"), result)
    }

    @Test
    fun `icons that never overflow are kept even past the limit`() {
        val result = split(
            1,
            item("a", OverflowMode.NEVER_OVERFLOW),
            item("b", OverflowMode.NEVER_OVERFLOW),
            item("c"),
        )
        assertEquals(listOf("a", "b") to listOf("c"), result)
    }
}
