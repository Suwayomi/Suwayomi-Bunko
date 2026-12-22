/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.chapter

import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ChapterSelection {
    private val _ids = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())
    val ids: StateFlow<ImmutableSet<Long>> = _ids.asStateFlow()

    private var lastSelectedId: Long? = null

    fun select(id: Long) {
        _ids.update { it.add(id) }
        lastSelectedId = id
    }

    fun extendTo(
        id: Long,
        visibleIds: List<Long>,
    ) {
        _ids.update { selected ->
            val from = lastSelectedId?.takeIf { it in selected }?.let(visibleIds::indexOf) ?: -1
            val to = visibleIds.indexOf(id)
            selected.addAll(if (from < 0 || to < 0) listOf(id) else visibleIds.subList(minOf(from, to), maxOf(from, to) + 1))
        }
        lastSelectedId = id
    }

    fun unselect(id: Long) {
        _ids.update { it.remove(id) }
    }

    fun selectAll(visibleIds: List<Long>) {
        _ids.value = visibleIds.toPersistentSet()
    }

    fun invert(visibleIds: List<Long>) {
        _ids.update { selected -> visibleIds.filterNot { it in selected }.toPersistentSet() }
    }

    fun clear() {
        _ids.value = persistentSetOf()
    }
}
