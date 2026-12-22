/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.release

import dev.bunko.domain.BuildConfig
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VersionTest {
    private val version = parse(BuildConfig.VERSION)

    private val released = File("../CHANGELOG.md").readLines()
        .mapNotNull { HEADING.matchEntire(it)?.groupValues?.get(1) }
        .map(::parse)

    @Test
    fun `the version is semver and no older than the last release`() {
        assertTrue(released.isNotEmpty())
        assertTrue(released.all { compare(it, version) <= 0 }, "${BuildConfig.VERSION} is older than a release")
    }

    @Test
    fun `the migration code counts the releases before this one`() {
        val earlier = released.count { compare(it, version) < 0 }
        assertEquals(FIRST_CODE + earlier, BuildConfig.MIGRATION_CODE)
    }

    private companion object {
        const val FIRST_CODE = 6
        val HEADING = Regex("""## (\d+\.\d+\.\d+)""")

        fun parse(text: String): List<Int> {
            val parts = text.split('.').map(String::toInt)
            assertEquals(3, parts.size, text)
            return parts
        }

        fun compare(
            a: List<Int>,
            b: List<Int>,
        ): Int = a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
    }
}
