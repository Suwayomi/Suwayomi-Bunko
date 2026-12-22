/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.offline.model.OfflineState
import dev.bunko.ui.base.chapter.ChapterDownloadItem
import dev.bunko.ui.manga.components.ChapterSettingsActions
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlin.time.Instant

@Immutable
data class MangaHeaderState(
    val manga: Manga?,
    val isLoading: Boolean,
    val isRefreshing: Boolean,
    val duplicates: ImmutableList<Manga>,
)

@Stable
data class ChapterListState(
    val chapters: ImmutableList<ChapterDownloadItem>,
    val displayChapters: ImmutableList<ChapterDownloadItem>,
    val options: ChapterListOptions,
    val optionsCustomised: Boolean,
    val scanlators: ImmutableList<String>,
    val missingCount: Int,
    val resumeChapter: ChapterDownloadItem?,
    val offlineStates: Map<Long, OfflineState>,
    val dateTimeFormatter: (Instant) -> String,
)

@Stable
data class ChapterSelectionState(
    val ids: ImmutableSet<Long> = persistentSetOf(),
    val items: ImmutableList<ChapterDownloadItem> = persistentListOf(),
) {
    val inActionMode: Boolean get() = ids.isNotEmpty()
}

@Immutable
data class CategoryChoice(
    val available: ImmutableList<Category>,
    val current: ImmutableList<Category>,
)

interface MangaActions : ChapterSettingsActions {
    fun loadManga()

    fun loadChapters()

    fun refreshManga()

    fun toggleFavorite()

    fun setCategories()

    fun addFavorite(
        categories: List<Category>,
        oldCategories: List<Category>,
    )

    suspend fun createCategory(name: String): Category?

    fun addAnyway()

    fun dismissDuplicates()

    fun downloadNext(next: Int)

    fun downloadUnread()

    fun downloadAll()

    fun downloadChapters()

    fun saveUnreadOffline(count: Int?)

    fun markRead(id: Long?)

    fun markUnread(id: Long?)

    fun bookmarkChapter(id: Long?)

    fun unBookmarkChapter(id: Long?)

    fun markPreviousRead(index: Int)

    fun downloadChapter(chapterId: Long)

    fun deleteDownload(id: Long?)

    fun stopDownloadingChapter(chapterId: Long)

    fun saveOffline(id: Long?)

    fun removeOffline(id: Long?)

    fun selectChapter(id: Long)

    fun longPressChapter(id: Long)

    fun unselectChapter(id: Long)

    fun selectAll()

    fun invertSelection()

    fun clearSelection()
}
