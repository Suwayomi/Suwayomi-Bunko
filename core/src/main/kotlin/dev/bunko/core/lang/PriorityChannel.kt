/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import java.util.PriorityQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelIterator
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

class PriorityChannel<T : Any>(
    private val maxCapacity: Int = MAX_BUFFERED,
    scope: CoroutineScope,
    comparator: Comparator<T>,
) {
    private val inChannel = Channel<List<T>>(Channel.RENDEZVOUS)
    private val outChannel = Channel<T>(Channel.RENDEZVOUS)
    private val buffer = PriorityQueue(INITIAL_CAPACITY, comparator)
    private var open = true

    init {
        require(maxCapacity >= 2) {
            "priorityChannel maxCapacity < 2 does not make any sense"
        }

        scope.launch {
            try {
                pump()
            } finally {
                outChannel.close()
            }
        }
    }

    suspend fun send(element: T) = inChannel.send(listOf(element))

    suspend fun sendAll(elements: Collection<T>) {
        if (elements.isNotEmpty()) inChannel.send(elements.toList())
    }

    operator fun iterator(): ChannelIterator<T> = outChannel.iterator()

    fun close() = inChannel.close()

    private suspend fun pump() {
        while (open || buffer.isNotEmpty()) {
            when {
                buffer.isEmpty() -> accept(inChannel.receiveCatching())
                !open || buffer.size >= maxCapacity -> outChannel.send(buffer.remove())
                else -> {
                    val head: T = buffer.element()
                    select<Any?> {
                        inChannel.onReceiveCatching { accept(it) }
                        outChannel.onSend(head) { buffer.remove() }
                    }
                }
            }
        }
    }

    private fun accept(result: ChannelResult<List<T>>) {
        val elements = result.getOrNull()
        if (elements != null) buffer.addAll(elements) else open = false
    }

    private companion object {
        const val INITIAL_CAPACITY = 11

        const val MAX_BUFFERED = 4096
    }
}
