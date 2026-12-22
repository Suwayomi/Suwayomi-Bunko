/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaStatus
import java.text.Collator
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryOrderTest {
    private fun manga(
        id: Long,
        title: String,
        status: MangaStatus = MangaStatus.ONGOING,
        author: String? = null,
        unread: Int? = null,
    ) = Manga(
        id = id,
        sourceId = 1,
        url = "/$id",
        title = title,
        thumbnailUrl = null,
        initialized = true,
        inLibrary = true,
        status = status,
        chaptersLastFetchedAt = null,
        author = author,
        unreadCount = unread,
    )

    private val titles =
        listOf("banana", "Apple", "cherry", "apple pie", "Éclair", "eclair", "Zebra", "äpfel", "Ångström", "10 Days", "2 Days", "zebra")
            .mapIndexed { i, title -> manga(i.toLong(), title) }

    private fun before(
        locale: Locale,
        ascending: Boolean,
    ): List<Manga> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        val comparator = Comparator<Manga> { a, b -> collator.compare(a.title.lowercase(locale), b.title.lowercase(locale)) }
        return titles.sortedWith(if (ascending) comparator else comparator.reversed())
    }

    @Test
    fun titlesSortAsTheCollatorComparatorDid() {
        for (locale in listOf(Locale.ENGLISH, Locale.GERMAN, Locale.forLanguageTag("sv"), Locale.JAPANESE)) {
            for (ascending in listOf(true, false)) {
                val got = libraryOrder(Sort.ALPHABETICAL, ascending, locale).sort(titles)
                assertEquals(before(locale, ascending).map { it.title }, got.map { it.title }, "$locale ascending=$ascending")
            }
        }
    }

    @Test
    fun unreadKeepsTitlesWithNothingUnreadLast() {
        val items = listOf(manga(1, "a", unread = 0), manga(2, "b", unread = 5), manga(3, "c", unread = null), manga(4, "d", unread = 2))
        assertEquals(listOf(4L, 2L, 1L, 3L), libraryOrder(Sort.UNREAD, true, Locale.ENGLISH).sort(items).map { it.id })
        assertEquals(listOf(2L, 4L, 1L, 3L), libraryOrder(Sort.UNREAD, false, Locale.ENGLISH).sort(items).map { it.id })
    }

    @Test
    fun everyWordOfAQueryMustMatchSomewhere() {
        val items = listOf(
            manga(1, "One Piece", author = "Oda"),
            manga(2, "One Punch", status = MangaStatus.COMPLETED),
            manga(3, "Piece of Cake"),
        )
        assertEquals(listOf(1L), items.matching("one oda").map { it.id })
        assertEquals(listOf(1L, 3L), items.matching("piece").map { it.id })
        assertEquals(listOf(2L), items.matching("completed").map { it.id })
        assertEquals(items, items.matching("  "))
    }
}
