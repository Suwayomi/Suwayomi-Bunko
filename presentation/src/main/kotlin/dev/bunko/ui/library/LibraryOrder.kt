/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.manga.model.Manga
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

internal fun interface LibraryOrder {
    fun sort(items: List<Manga>): List<Manga>
}

internal fun libraryOrder(
    sort: Sort,
    ascending: Boolean,
    locale: Locale,
): LibraryOrder {
    val comparison = comparison(sort, ascending) ?: return LibraryOrder { items -> items.sortedByTitle(locale, ascending) }
    val comparator = Comparator(comparison)
    val ordered = if (ascending) comparator else comparator.reversed()
    return LibraryOrder { items -> items.sortedWith(ordered) }
}

private fun List<Manga>.sortedByTitle(
    locale: Locale,
    ascending: Boolean,
): List<Manga> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
    val byKey = compareBy<Pair<CollationKey, Manga>> { it.first }
    return map { collator.getCollationKey(it.title.lowercase(locale)) to it }
        .sortedWith(if (ascending) byKey else byKey.reversed())
        .map { it.second }
}

private fun comparison(
    sort: Sort,
    ascending: Boolean,
): ((Manga, Manga) -> Int)? =
    when (sort) {
        Sort.ALPHABETICAL -> null

        Sort.UNREAD -> { a, b ->
            when {
                (a.unreadCount ?: 0) == (b.unreadCount ?: 0) -> 0

                a.unreadCount == null || a.unreadCount == 0 -> if (ascending) 1 else -1

                b.unreadCount == null || b.unreadCount == 0 -> if (ascending) -1 else 1

                else -> (a.unreadCount ?: 0).compareTo(b.unreadCount ?: 0)
            }
        }

        Sort.DATE_ADDED -> { a, b -> a.inLibraryAt.compareTo(b.inLibraryAt) }

        Sort.LAST_READ -> { a, b -> (a.lastReadAt ?: 0).compareTo(b.lastReadAt ?: 0) }

        Sort.LATEST_CHAPTER -> { a, b -> (a.latestUploadAt ?: 0).compareTo(b.latestUploadAt ?: 0) }

        Sort.LATEST_FETCHED -> { a, b -> (a.latestFetchAt ?: 0).compareTo(b.latestFetchAt ?: 0) }

        Sort.LAST_UPDATE_CHECK -> { a, b -> (a.chaptersLastFetchedAt ?: 0).compareTo(b.chaptersLastFetchedAt ?: 0) }

        Sort.TOTAL_CHAPTERS -> { a, b -> (a.chapterCount ?: 0).compareTo(b.chapterCount ?: 0) }

        Sort.DOWNLOADED -> { a, b -> (a.downloadCount ?: 0).compareTo(b.downloadCount ?: 0) }
    }

internal fun List<Manga>.matching(query: String): List<Manga> {
    if (query.isBlank()) return this
    val words = query.split(" ")
    return filter { manga ->
        words.all { word ->
            manga.title.contains(word, true) ||
                manga.author.orEmpty().contains(word, true) ||
                manga.artist.orEmpty().contains(word, true) ||
                manga.genre.any { it.contains(word, true) } ||
                manga.description.orEmpty().contains(word, true) ||
                manga.status.name.contains(word, true)
        }
    }
}
