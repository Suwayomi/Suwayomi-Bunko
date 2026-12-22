/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.chapter.interactor.RefreshChapters
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.server.ServerRejectedException
import dev.bunko.domain.source.interactor.GetSearchManga
import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.service.SourceRepository
import dev.bunko.domain.testChapter
import dev.bunko.domain.testManga
import dev.bunko.domain.unused
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class FindMigrationMatchSearchTest {
    private class Search(
        val after: Long,
        val title: String?,
        val newestChapter: Float = 1f,
    )

    private val searched = mutableListOf<Long>()

    private fun finder(sources: Map<Long, Search>): FindMigrationMatch {
        val sourceRepository = object : SourceRepository by unused() {
            override suspend fun getSearchResults(
                sourceId: Long,
                pageNum: Int,
                searchTerm: String?,
                filters: List<SourceFilter>?,
            ): MangaPage {
                searched += sourceId
                val search = sources.getValue(sourceId)
                delay(search.after)
                val title = search.title ?: throw ServerRejectedException("source $sourceId is down")
                return MangaPage(listOf(testManga(100 + sourceId, title, sourceId)), hasNextPage = false)
            }
        }
        val chapterRepository = object : ChapterRepository by unused() {
            override suspend fun fetchChapters(mangaId: Long): List<Chapter> =
                listOf(testChapter(mangaId * 10, mangaId, sources.getValue(mangaId - 100).newestChapter))
        }
        val listeners = ServerListeners()
        return FindMigrationMatch(GetSearchManga(sourceRepository), RefreshChapters(chapterRepository, listeners))
    }

    private val wanted = testManga(1, "The Title", sourceId = 9)

    @Test
    fun theFirstSourceInOrderWinsEvenIfALaterOneAnswersFirst() = runTest {
        val finder = finder(mapOf(1L to Search(10, null), 2L to Search(300, "The Title"), 3L to Search(10, "The Title")))
        val match = finder.await(wanted, listOf(9, 1, 2, 3)).getOrThrow()
        assertEquals(2L, match?.manga?.sourceId)
        assertEquals(listOf(1L, 2L, 3L), searched)
    }

    @Test
    fun aFailureIsTheAnswerOnlyWhenNothingMatched() = runTest {
        val failed = finder(mapOf(1L to Search(10, null), 2L to Search(10, "Something Else"))).await(wanted, listOf(1, 2))
        assertIs<ServerRejectedException>(failed.exceptionOrNull())
        val none = finder(mapOf(1L to Search(10, "Something Else"))).await(wanted, listOf(1)).getOrThrow()
        assertNull(none)
    }

    @Test
    fun byChapterNumberTheNewestWinsAndTiesKeepTheEarlier() = runTest {
        val sources = mapOf(
            1L to Search(10, "The Title", newestChapter = 5f),
            2L to Search(10, "The Title", newestChapter = 12f),
            3L to Search(10, "The Title", newestChapter = 12f),
            4L to Search(10, null),
        )
        val match = finder(sources).await(wanted, listOf(1, 2, 3, 4), byChapterNumber = true).getOrThrow()
        assertEquals(2L, match?.manga?.sourceId)
    }
}
