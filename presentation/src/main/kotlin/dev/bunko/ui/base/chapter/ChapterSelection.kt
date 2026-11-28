/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.chapter

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ChapterSelection {
    private val _ids = MutableStateFlow<ImmutableList<Long>>(persistentListOf())
    val ids: StateFlow<ImmutableList<Long>> = _ids.asStateFlow()

    private var lastSelectedId: Long? = null

    fun select(id: Long) {
        _ids.update { (it + id).distinct().toImmutableList() }
        lastSelectedId = id
    }

    fun extendTo(
        id: Long,
        visibleIds: List<Long>,
    ) {
        _ids.update { selected ->
            val from = lastSelectedId?.takeIf { it in selected }?.let(visibleIds::indexOf) ?: -1
            val to = visibleIds.indexOf(id)
            val added = if (from < 0 || to < 0) listOf(id) else visibleIds.subList(minOf(from, to), maxOf(from, to) + 1)
            (selected + added).distinct().toImmutableList()
        }
        lastSelectedId = id
    }

    fun unselect(id: Long) {
        _ids.update { (it - id).toImmutableList() }
    }

    fun selectAll(visibleIds: List<Long>) {
        _ids.value = visibleIds.toImmutableList()
    }

    fun invert(visibleIds: List<Long>) {
        _ids.update { selected -> (visibleIds - selected.toSet()).toImmutableList() }
    }

    fun clear() {
        _ids.value = persistentListOf()
    }
}
