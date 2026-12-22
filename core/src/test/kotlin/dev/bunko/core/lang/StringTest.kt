/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import kotlin.test.Test
import kotlin.test.assertEquals

class StringTest {
    @Test
    fun `a text that fits is unchanged`() {
        assertEquals("abc", "abc".chop(3))
        assertEquals("𠀋𠀋𠀋", "𠀋𠀋𠀋".chop(3))
    }

    @Test
    fun `a longer text is cut by code point and marked`() {
        assertEquals("ab…", "abcd".chop(3))
        assertEquals("𠀋𠀋…", "𠀋𠀋𠀋𠀋".chop(3))
        assertEquals("😀…", "😀😀😀".chop(2))
    }
}
