/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.discord

import dev.bunko.core.cadence.ANILIST_COVER_RETRY
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal class CoverCache(
    private val capacity: Int = CAPACITY,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    sealed interface Cover {
        data class Known(val asset: String?) : Cover

        data object Unknown : Cover
    }

    private sealed interface Entry {
        data class Answer(val asset: String?) : Entry

        data class Failed(val at: TimeMark) : Entry
    }

    private val entries = object : LinkedHashMap<Long, Entry>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Entry>?) = size > capacity
    }
    private val lock = Mutex()

    suspend fun get(mangaId: Long): Cover =
        lock.withLock {
            when (val entry = entries[mangaId]) {
                is Entry.Answer -> Cover.Known(entry.asset)
                is Entry.Failed -> if (entry.at.elapsedNow() < ANILIST_COVER_RETRY) Cover.Known(null) else Cover.Unknown
                null -> Cover.Unknown
            }
        }

    suspend fun answer(mangaId: Long, asset: String?) {
        lock.withLock { entries[mangaId] = Entry.Answer(asset) }
    }

    suspend fun failed(mangaId: Long) {
        lock.withLock { entries[mangaId] = Entry.Failed(time.markNow()) }
    }

    private companion object {
        const val CAPACITY = 64
    }
}
