/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.util.system

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SaveThrottledTest {
    @Test
    fun aSamplingRunIsSavedAtEachGapAndAtItsEnd() =
        runTest {
            val accents = MutableStateFlow(0)
            val saved = mutableListOf<Int>()
            val saving = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            saving.launch { accents.saveThrottled(5.seconds) { saved += it } }
            runCurrent()
            for (i in 1..400) {
                accents.value = i
                delay(25.milliseconds)
            }
            advanceTimeBy(6.seconds)
            runCurrent()
            assertEquals(listOf(1, 200, 400), saved)
            saving.cancel()
        }

    @Test
    fun nothingIsSavedBeforeAChange() =
        runTest {
            val accents = MutableStateFlow(0)
            val saved = mutableListOf<Int>()
            val saving = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            saving.launch { accents.saveThrottled(5.seconds) { saved += it } }
            advanceTimeBy(20.seconds)
            assertEquals(emptyList(), saved)
            saving.cancel()
        }
}
