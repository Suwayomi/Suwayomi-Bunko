/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import kotlin.test.Test
import kotlin.test.assertEquals

class GetDuplicateLibraryMangaTest {
    @Test
    fun dropsBracketedPartsAndEdgePunctuation() {
        val cases = mapOf(
            "Berserk (Official Colored) [Digital]" to "Berserk",
            "  One   Piece!! " to "One Piece",
            "Re:Zero (Light Novel" to "Re:Zero (Light Novel",
            "a (b [c] d) e" to "a e",
            "Title 【Official】 {Digital}" to "Title",
            "[Oneshot]" to "",
            "「Kanji」 タイトル" to "Kanji」 タイトル",
        )
        assertEquals(cases, cases.mapValues { (title, _) -> GetDuplicateLibraryManga.searchTitle(title) })
    }
}
