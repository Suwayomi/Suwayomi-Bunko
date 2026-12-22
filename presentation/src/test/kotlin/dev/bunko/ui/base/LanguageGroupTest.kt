/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LanguageGroupTest {
    private lateinit var saved: Locale

    @BeforeTest
    fun english() {
        saved = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun restore() {
        Locale.setDefault(saved)
    }

    @Test
    fun allComesFirstThenLanguagesByNameThenOther() {
        val items = listOf("other:a", "ja:b", "all:c", "de:d", "en:e", "ja:f")
        val groups = items.groupedByLanguage { it.substringBefore(':') }
        assertEquals(
            listOf(
                LanguageGroup.All,
                LanguageGroup.Language("en"),
                LanguageGroup.Language("de"),
                LanguageGroup.Language("ja"),
                LanguageGroup.Other,
            ),
            groups.map { it.first },
        )
        assertEquals(listOf("ja:b", "ja:f"), groups.first { it.first == LanguageGroup.Language("ja") }.second)
    }

    @Test
    fun languagesAreOrderedByTheirNamesInTheAppsLanguage() {
        Locale.setDefault(Locale.GERMAN)
        val groups = listOf("en", "de", "ja").groupedByLanguage { it }.map { it.first }
        assertEquals(listOf("de", "en", "ja").map(LanguageGroup::Language), groups)
    }

    @Test
    fun keysAreStableAndDistinct() {
        val keys = listOf(LanguageGroup.All, LanguageGroup.Other, LanguageGroup.Language("all"), LanguageGroup.Language("en")).map { it.key }
        assertEquals(keys.toSet().size, keys.size)
    }
}
