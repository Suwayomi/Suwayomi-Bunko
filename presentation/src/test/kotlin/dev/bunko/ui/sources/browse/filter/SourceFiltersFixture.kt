/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.filter

import androidx.lifecycle.SavedStateHandle
import dev.bunko.domain.source.interactor.GetFilterList
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.model.sourcefilters.SourceFilter.Sort.SelectionChange
import dev.bunko.domain.source.model.sourcefilters.SourceFilter.TriState.TriStateValue
import dev.bunko.domain.source.service.SourceRepository
import dev.bunko.ui.unused
import dev.bunko.uicore.vm.ContextWrapper
import org.robolectric.RuntimeEnvironment

internal fun everyFilter() = listOf(
    SourceFilter.Header(0, "Narrow it down"),
    SourceFilter.Separator(1, ""),
    SourceFilter.Text(2, "Author", default = "Anyone"),
    SourceFilter.Checkbox(3, "Completed", default = false),
    SourceFilter.TriState(4, "Colour", default = TriStateValue.IGNORE),
    SourceFilter.Select(5, "Type", values = listOf("Any", "Manga"), default = 0),
    SourceFilter.Sort(6, "Order", values = listOf("Title", "Date"), default = SelectionChange(ascending = true, index = 0)),
    SourceFilter.Group(
        7,
        "Genres",
        value = listOf(
            SourceFilter.Checkbox(0, "Drama", default = false),
            SourceFilter.Text(1, "Tag", default = ""),
        ),
    ),
)

internal fun sourceFiltersViewModel(load: suspend () -> List<SourceFilter>) =
    SourceFiltersViewModel(
        sourceId = 1,
        getFilterList = GetFilterList(
            object : SourceRepository by unused() {
                override suspend fun getFilterList(sourceId: Long) = load()
            },
        ),
        contextWrapper = ContextWrapper(RuntimeEnvironment.getApplication()),
        savedStateHandle = SavedStateHandle(),
    )
