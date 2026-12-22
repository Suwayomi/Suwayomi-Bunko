/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.category.interactor.UpdateMangasCategories
import dev.bunko.domain.category.service.CategoryRepository
import dev.bunko.domain.unused
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateMangasCategoriesTest {
    private val requests = mutableListOf<Triple<List<Long>, List<Long>, List<Long>>>()

    private val repository = object : CategoryRepository by unused() {
        override suspend fun updateMangasCategories(
            mangaIds: Collection<Long>,
            add: Collection<Long>,
            remove: Collection<Long>,
        ) {
            requests += Triple(mangaIds.toList(), add.toList(), remove.toList())
        }
    }

    private val listeners = ServerListeners()

    private fun refreshed(block: suspend () -> Unit): List<Long> {
        val seen = mutableListOf<Long>()
        runTest {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                listeners.combineCategoryManga(flowOf(Unit), predicate = { seen += it; false }).collect {}
            }
            block()
        }
        return seen
    }

    @Test
    fun oneRequestForEveryTitleWithoutDefault() {
        val refreshed = refreshed {
            UpdateMangasCategories(repository, listeners).await(listOf(1, 2, 3), add = listOf(0, 4, 4), remove = listOf(5)).getOrThrow()
        }
        assertEquals(listOf(Triple(listOf(1L, 2L, 3L), listOf(4L), listOf(5L))), requests)
        assertEquals(listOf(4L, 5L, 0L), refreshed)
    }

    @Test
    fun onlyDefaultSendsNothingButRefreshesDefault() {
        val refreshed = refreshed { UpdateMangasCategories(repository, listeners).await(listOf(1), add = listOf(0)).getOrThrow() }
        assertEquals(emptyList(), requests)
        assertEquals(listOf(0L), refreshed)
    }
}
