/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.ui.reader.loader.PagesState
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderPage
import dev.bunko.ui.reader.model.MoveTo
import dev.bunko.ui.reader.model.ReaderPageSeparator
import dev.bunko.ui.reader.model.ViewerChapters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PageToLoadTest {
    private fun chapter(id: Long) =
        ReaderChapter(
            Chapter(
                id = id, url = "/$id", name = "Chapter $id", uploadDate = 0, chapterNumber = id.toFloat(), scanlator = null,
                mangaId = 1, read = false, bookmarked = false, lastPageRead = 0, index = id.toInt(), fetchedAt = 0,
                realUrl = null, pageCount = null, lastReadAt = null, downloaded = false, meta = Chapter.ChapterMeta(),
            ),
        )

    private fun ReaderChapter.loadedWith(count: Int): List<ReaderPage> {
        val pages = List(count) { index ->
            ReaderPage(
                url = "page/$index",
                index2 = index,
                bitmap = MutableStateFlow(null),
                bitmapInfo = MutableStateFlow(null),
                status = MutableStateFlow(ReaderPage.Status.QUEUE),
                error = MutableStateFlow(null),
                chapter = this,
            )
        }
        state = ReaderChapter.State.Loaded(MutableStateFlow(PagesState.Success(pages)))
        runBlocking { withTimeout(5_000) { this@loadedWith.pages.first { it is PagesState.Success } } }
        return pages
    }

    @Test
    fun aPageLoadsItself() {
        val pages = chapter(1).loadedWith(3)
        assertSame(pages[1], pages[1].pageToLoad())
    }

    @Test
    fun theStripsEndLoadsTheLastPage() {
        val current = chapter(1)
        val pages = current.loadedWith(5)
        assertSame(pages.last(), ReaderPageSeparator(current, null).pageToLoad())
    }

    @Test
    fun theStripsStartLoadsTheFirstPage() {
        val current = chapter(1)
        val pages = current.loadedWith(5)
        assertSame(pages.first(), ReaderPageSeparator(null, current).pageToLoad())
    }

    @Test
    fun nothingLoadedNothingToLoad() {
        assertNull(ReaderPageSeparator(chapter(1), chapter(2)).pageToLoad())
    }

    @Test
    fun twoLoadsOfOneChapterAreDifferentChapters() {
        val first = chapter(1)
        val again = chapter(1)
        assertNotEquals(first, again)
        val chapters = ViewerChapters(currChapter = chapter(2), prevChapter = first, nextChapter = null)
        assertEquals(MoveTo.Previous, chapters.directionOf(first))
        assertNull(chapters.directionOf(again))
    }
}
