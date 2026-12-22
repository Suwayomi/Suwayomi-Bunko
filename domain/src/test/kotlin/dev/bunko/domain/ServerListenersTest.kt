/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ServerListenersTest {
    private val listeners = ServerListeners()

    private fun <T> TestScope.collected(flow: Flow<T>): List<T> {
        val seen = mutableListOf<T>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect { seen += it } }
        return seen
    }

    private var fetches = 0
    private val fetch = flow { emit(++fetches) }

    @Test
    fun updatesArriveInOrderWithoutNegativeIds() = runTest {
        val seen = collected(listeners.mangaListener)
        listeners.updateManga(1)
        listeners.updateManga(2, -1)
        listeners.updateManga(-5)
        listeners.updateManga(listOf(3L, 4L))
        assertEquals(listOf(listOf(1L), listOf(2L), listOf(3L, 4L)), seen)
    }

    @Test
    fun mangaUpdatesRefetchForTheTitlesThePredicateAccepts() = runTest {
        val seen = collected(listeners.combineMangaUpdates(fetch, predicate = { 7L in it }))
        listeners.updateManga(1)
        listeners.updateManga(7)
        listeners.updateLibrary()
        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun theCachedFlowComesFirstOnly() = runTest {
        val seen = collected(listeners.combineMangaUpdates(flowOf("network"), cached = flowOf("cache")))
        listeners.updateManga(1)
        assertEquals(listOf("cache", "network"), seen)
    }

    @Test
    fun categoryListsRefetchForTheirCategoryTheirTitlesAndTheLibrary() = runTest {
        val seen = collected(listeners.combineCategoryManga(fetch, predicate = { it == 2L }, holdsManga = { 5L in it }))
        listeners.updateCategoryManga(1)
        listeners.updateCategoryManga(2)
        listeners.updateManga(4)
        listeners.updateManga(5)
        listeners.updateLibrary()
        listeners.updateSources()
        assertEquals(listOf(1, 2, 3, 4), seen)
    }

    @Test
    fun sourcesRefetchOnlyForSources() = runTest {
        val seen = collected(listeners.combineSources(fetch))
        listeners.updateLibrary()
        listeners.updateSources()
        assertEquals(listOf(1, 2), seen)
    }
}
