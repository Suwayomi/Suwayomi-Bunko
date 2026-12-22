/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.offline

import dev.bunko.domain.offline.OfflineChapters
import dev.bunko.ui.reader.message
import dev.bunko.ui.reader.toReaderFailure
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Length
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val TOAST_WINDOW = 30.seconds

fun OfflineChapters.toastFailures(
    scope: CoroutineScope,
    contextWrapper: ContextWrapper,
) {
    var last: Pair<String, TimeMark>? = null
    failures
        .onEach { error ->
            val message = contextWrapper.toPlatformString(error.toReaderFailure().message)
            val previous = last
            if (previous != null && previous.first == message && previous.second.elapsedNow() < TOAST_WINDOW) return@onEach
            last = message to TimeSource.Monotonic.markNow()
            contextWrapper.toast(message, Length.SHORT)
        }
        .launchIn(scope)
}
