/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.sources.browse.filter.model.SourceFiltersView
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class SourceLayout(
    val displayMode: DisplayMode,
    val gridColumns: Int,
    val gridSize: Int,
)

@Immutable
data class SourceListing(
    val mangas: ImmutableList<Manga>,
    val loading: Boolean,
    val hasNextPage: Boolean,
    val pageFailed: Boolean,
)

@Immutable
data class SourceSearch(
    val query: String?,
    val isSearching: Boolean,
    val isLatest: Boolean,
)

@Stable
data class SourceFilterState(
    val filters: ImmutableList<SourceFiltersView<*, *>>,
    val activeCount: Int,
    val showing: Boolean,
    val buttonShown: Boolean,
)

interface SourceActions {
    fun openManga(mangaId: Long)

    fun back()

    fun openSettings(sourceId: Long)

    fun search(query: String)

    fun submitSearch()

    fun setMode(latest: Boolean)

    fun loadNextPage()

    fun retry()

    fun selectDisplayMode(displayMode: DisplayMode)

    fun setShowingFilters(showing: Boolean)

    fun applyFilters()

    fun resetFilters()
}
