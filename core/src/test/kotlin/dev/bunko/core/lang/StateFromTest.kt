/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.lang

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class StateFromTest {
    private data class Pair(
        val a: Int,
        val b: String,
    )

    @Test
    fun startsFromTheCurrentValuesAndFollowsEverySource() =
        runTest(UnconfinedTestDispatcher()) {
            val a = MutableStateFlow(1)
            val b = MutableStateFlow("x")
            val state = backgroundScope.stateFrom(a, b, started = SharingStarted.Eagerly) { Pair(a.value, b.value) }
            assertEquals(Pair(1, "x"), state.value)
            a.value = 2
            assertEquals(Pair(2, "x"), state.value)
            b.value = "y"
            assertEquals(Pair(2, "y"), state.value)
        }

    @Test
    fun anEqualStateIsNotEmittedAgain() =
        runTest(UnconfinedTestDispatcher()) {
            val a = MutableStateFlow(1)
            val b = MutableStateFlow(10)
            val state = backgroundScope.stateFrom(a, b) { a.value + b.value > 5 }
            val seen = mutableListOf<Boolean>()
            backgroundScope.launch { state.collect { seen += it } }
            a.value = 2
            b.value = 20
            b.value = 0
            assertEquals(listOf(true, false), seen)
        }
}
