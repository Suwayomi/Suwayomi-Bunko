/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

import com.diamondedge.logging.logging
import dev.bunko.core.cadence.REPLACED_CLIENT_GRACE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val log = logging("FollowingClient")

fun <K, C : Any> followingClient(
    scope: CoroutineScope,
    keys: StateFlow<K>,
    build: (K) -> C,
    close: (C) -> Unit,
    retired: (K) -> Unit = {},
): StateFlow<C> {
    var key = keys.value
    val client = MutableStateFlow(build(key))
    scope.launch {
        keys.collect { next ->
            if (next == key) return@collect
            val old = client.value
            val oldKey = key
            key = next
            client.value = build(next)
            scope.launch {
                delay(REPLACED_CLIENT_GRACE)
                runCatching { close(old) }.onFailure { log.warn(it) { "Closing a replaced client failed" } }
                retired(oldKey)
            }
        }
    }
    return client.asStateFlow()
}
