/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain

import dev.bunko.core.di.AppScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.withIndex
import me.tatarka.inject.annotations.Inject

@AppScope
@Inject
class ServerListeners {
    private val mangaUpdates = MutableSharedFlow<List<Long>>(extraBufferCapacity = Channel.UNLIMITED)
    val mangaListener = mangaUpdates.asSharedFlow()

    private val categoryMangaUpdates = MutableSharedFlow<Long>(extraBufferCapacity = Channel.UNLIMITED)

    private val libraryUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val libraryUpdated = libraryUpdates.asSharedFlow()

    private val sourcesUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun <T> combineMangaUpdates(
        flow: Flow<T>,
        cached: Flow<T>? = null,
        predicate: (suspend (List<Long>) -> Boolean)? = null,
    ): Flow<T> = refreshing(flow, cached, mangaUpdates.filtered(predicate), libraryUpdates)

    fun <T> combineCategoryManga(
        flow: Flow<T>,
        cached: Flow<T>? = null,
        predicate: (suspend (Long) -> Boolean)? = null,
        holdsManga: (suspend (List<Long>) -> Boolean)? = null,
    ): Flow<T> =
        refreshing(
            flow,
            cached,
            categoryMangaUpdates.filtered(predicate),
            *listOfNotNull(holdsManga?.let { mangaUpdates.filter(it) }).toTypedArray(),
            libraryUpdates,
        )

    fun <T> combineSources(flow: Flow<T>): Flow<T> = refreshing(flow, null, sourcesUpdates)

    fun updateManga(ids: Collection<Long>) {
        val valid = ids.filter { it >= 0 }
        if (valid.isNotEmpty()) mangaUpdates.tryEmit(valid)
    }

    fun updateManga(vararg ids: Long) = updateManga(ids.asList())

    fun updateCategoryManga(id: Long) {
        categoryMangaUpdates.tryEmit(id)
    }

    fun updateLibrary() {
        libraryUpdates.tryEmit(Unit)
    }

    fun updateSources() {
        sourcesUpdates.tryEmit(Unit)
    }

    private fun <T> Flow<T>.filtered(predicate: (suspend (T) -> Boolean)?): Flow<T> = if (predicate == null) this else filter(predicate)

    private fun <T> refreshing(
        flow: Flow<T>,
        cached: Flow<T>?,
        vararg triggers: Flow<*>,
    ): Flow<T> =
        merge(*triggers.map { trigger -> trigger.map { } }.toTypedArray())
            .onStart { emit(Unit) }
            .withIndex()
            .buffer(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
            .flatMapLatest { (index, _) -> if (index == 0 && cached != null) cached else flow }
}
