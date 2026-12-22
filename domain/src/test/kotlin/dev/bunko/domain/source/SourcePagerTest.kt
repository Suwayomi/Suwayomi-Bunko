/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.manga.interactor.GetManga
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.service.MangaRepository
import dev.bunko.domain.source.interactor.GetMangaPage
import dev.bunko.domain.source.interactor.SourcePager
import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.testManga
import dev.bunko.domain.unused
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class SourcePagerTest {
    private val fetched = mutableListOf<Long>()

    private val repository = object : MangaRepository by unused() {
        override fun getManga(
            mangaId: Long,
            cacheFirst: Boolean,
        ): Flow<Manga> {
            fetched += mangaId
            return flowOf(testManga(mangaId, title = "Changed $mangaId", inLibrary = true))
        }
    }

    private val listeners = ServerListeners()

    private val page = GetMangaPage { MangaPage(listOf(testManga(1), testManga(2), testManga(3)), hasNextPage = false) }

    private fun TestScope.screen() = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))

    private fun TestScope.pager(screen: CoroutineScope) =
        SourcePager(GetManga(repository, listeners), listeners, screen, page).also {
            it.loadNextPage()
            advanceUntilIdle()
        }

    @Test
    fun aChangedTitleIsFetchedAgainAndReplacedInPlace() = runTest {
        val screen = screen()
        val pager = pager(screen)
        listeners.updateManga(2, 9)
        advanceUntilIdle()
        assertEquals(listOf(2L), fetched)
        assertEquals(listOf("Title 1", "Changed 2", "Title 3"), pager.mangas.value.map { it.title })
        screen.cancel()
    }

    @Test
    fun itStopsWithItsScreen() = runTest {
        val screen = screen()
        val pager = pager(screen)
        screen.cancel()
        advanceUntilIdle()
        listeners.updateManga(1)
        advanceUntilIdle()
        assertFalse(pager.coroutineContext[Job]!!.isActive)
        assertEquals(emptyList(), fetched)
    }
}
