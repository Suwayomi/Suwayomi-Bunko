/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import androidx.compose.runtime.Immutable
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.ui.library.components.LibraryBadges
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class LibraryLayout(
    val displayMode: DisplayMode,
    val gridColumns: Int,
    val gridColumnsLandscape: Int,
    val gridSize: Int,
    val badges: LibraryBadges,
) {
    fun columns(landscape: Boolean) = if (landscape) gridColumnsLandscape else gridColumns
}

@Immutable
data class LibraryControls(
    val query: String,
    val onDeviceOnly: Boolean,
    val hasActiveFilters: Boolean,
    val isRefreshing: Boolean,
    val showingMenu: Boolean,
)

interface LibraryModelActions {
    fun updateQuery(query: String)

    fun toggleOnDeviceOnly()

    fun setSelectedPage(page: Int)

    fun setShowingMenu(showingMenu: Boolean)

    fun refreshCategory(index: Int)

    fun updateLibrary()

    fun stopUpdate()

    fun removeManga(mangaIds: Set<Long>)

    fun deleteDownloads(mangaIds: Set<Long>)

    fun setRead(
        mangaIds: Set<Long>,
        read: Boolean,
    )

    fun downloadUnread(mangaIds: Set<Long>)

    suspend fun categoriesOf(mangaIds: Set<Long>): ImmutableList<Category>?

    fun setCategories(
        mangaIds: Set<Long>,
        picked: List<Category>,
        old: List<Category>,
    )

    suspend fun createCategory(name: String): Category?
}

interface LibraryActions : LibraryModelActions {
    fun openManga(mangaId: Long)

    fun resume(
        chapterId: Long,
        mangaId: Long,
    )

    fun globalSearch(query: String)

    fun migrate(mangaIds: Set<Long>)

    fun restartLibraryUpdates()
}
