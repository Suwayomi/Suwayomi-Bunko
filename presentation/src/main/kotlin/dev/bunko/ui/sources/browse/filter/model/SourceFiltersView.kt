/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.filter.model

import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class SourceFiltersView<T : SourceFilter, R : Any?>(
    initial: R,
) {
    abstract val index: Int
    abstract val filter: T

    val name: String get() = filter.name

    private val _state = MutableStateFlow(initial)
    val state: StateFlow<R> = _state.asStateFlow()

    fun updateState(value: R) {
        _state.value = value
    }

    class CheckBox internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Checkbox,
    ) : SourceFiltersView<SourceFilter.Checkbox, Boolean>(filter.value)

    class Header internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Header,
    ) : SourceFiltersView<SourceFilter.Header, Any>(filter.name)

    class Separator internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Separator,
    ) : SourceFiltersView<SourceFilter.Separator, Any>(filter.name)

    class Text internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Text,
    ) : SourceFiltersView<SourceFilter.Text, String>(filter.value)

    class TriState internal constructor(
        override val index: Int,
        override val filter: SourceFilter.TriState,
    ) : SourceFiltersView<SourceFilter.TriState, SourceFilter.TriState.TriStateValue>(filter.value)

    class Select internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Select,
    ) : SourceFiltersView<SourceFilter.Select, Int>(filter.value)

    class Sort internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Sort,
    ) : SourceFiltersView<SourceFilter.Sort, SourceFilter.Sort.SelectionChange?>(filter.value)

    class Group internal constructor(
        override val index: Int,
        override val filter: SourceFilter.Group,
    ) : SourceFiltersView<SourceFilter.Group, List<SourceFiltersView<*, *>>>(
            filter.value.mapIndexed { itemIndex, sourceFilter -> SourceFiltersView(itemIndex, sourceFilter) },
        )
}

fun SourceFiltersView(
    index: Int,
    sourceFilter: SourceFilter,
): SourceFiltersView<*, *> =
    when (sourceFilter) {
        is SourceFilter.Checkbox -> SourceFiltersView.CheckBox(index, sourceFilter)
        is SourceFilter.Header -> SourceFiltersView.Header(index, sourceFilter)
        is SourceFilter.Separator -> SourceFiltersView.Separator(index, sourceFilter)
        is SourceFilter.Text -> SourceFiltersView.Text(index, sourceFilter)
        is SourceFilter.TriState -> SourceFiltersView.TriState(index, sourceFilter)
        is SourceFilter.Select -> SourceFiltersView.Select(index, sourceFilter)
        is SourceFilter.Sort -> SourceFiltersView.Sort(index, sourceFilter)
        is SourceFilter.Group -> SourceFiltersView.Group(index, sourceFilter)
    }
