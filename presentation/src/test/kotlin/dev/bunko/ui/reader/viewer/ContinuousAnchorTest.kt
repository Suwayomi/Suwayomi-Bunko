/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.viewer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.reader.model.Direction
import dev.bunko.ui.reader.model.PageMove
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderItem
import dev.bunko.ui.reader.model.ReaderPage
import dev.bunko.ui.reader.model.ReaderPageSeparator
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.runtime.snapshots.Snapshot
import dev.bunko.uicore.components.mangaAspectRatio

private class FakeBitmap(override val width: Int, override val height: Int) : ImageBitmap {
    override val colorSpace = androidx.compose.ui.graphics.colorspace.ColorSpaces.Srgb
    override val hasAlpha = false
    override val config = androidx.compose.ui.graphics.ImageBitmapConfig.Argb8888
    override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
    override fun prepareToDraw() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-mdpi")
class ContinuousAnchorTest {
    @get:Rule
    val rule = createComposeRule()

    private val decodes = AtomicInteger()

    private fun chapter(id: Long) =
        ReaderChapter(
            Chapter(id, "", "c$id", 0, id.toFloat(), null, 1, false, false, 0, id.toInt(), 0, null, null, null, false, Chapter.ChapterMeta()),
        )

    private fun pages(chapter: ReaderChapter, count: Int, w: Int, h: Int): List<ReaderPage> =
        List(count) { i ->
            val info = MutableStateFlow<ReaderPage.BitmapInfo?>(null)
            ReaderPage(
                url = "$i",
                index2 = i,
                bitmap = MutableStateFlow(
                    suspend {
                        decodes.incrementAndGet()
                        kotlinx.coroutines.delay(30)
                        info.value = ReaderPage.BitmapInfo(IntSize(w, h))
                        ReaderPage.ImageDecodeState.Success(FakeBitmap(w, h))
                    },
                ),
                bitmapInfo = info,
                status = MutableStateFlow(ReaderPage.Status.READY),
                error = MutableStateFlow(null),
                chapter = chapter,
            )
        }

    private fun switchChapter(count: Int, w: Int, h: Int, offset: Int, prepend: Boolean = false) {
        val (a, b, c) = listOf(chapter(1), chapter(2), chapter(3))
        val pa = pages(a, count, w, h)
        val pb = pages(b, count, w, h)
        val pc = pages(c, count, w, h)
        val withPrevious = (listOf(ReaderPageSeparator(null, a)) + pa + ReaderPageSeparator(a, b) + pb + ReaderPageSeparator(b, c) + pc).toImmutableList<ReaderItem>()
        val without = (listOf(ReaderPageSeparator(a, b)) + pb + ReaderPageSeparator(b, c) + pc + ReaderPageSeparator(c, null)).toImmutableList<ReaderItem>()
        val list = mutableStateOf<ImmutableList<ReaderItem>>(if (prepend) without else withPrevious)
        val reports = mutableListOf<ReaderItem>()
        rule.setContent {
            MaterialTheme {
                ContinuousReader(
                    modifier = Modifier, pages = list.value, direction = Direction.Down, maxSize = 0, padding = 0,
                    initialPage = pb.last(), initialPageOffset = offset,
                    loadingModifier = Modifier.widthIn(max = 700.dp).fillMaxWidth().aspectRatio(mangaAspectRatio), pageContentScale = ContentScale.FillWidth,
                    pageMoves = MutableSharedFlow<PageMove>(), retry = {}, progress = { reports += it }, updateLastPageReadOffset = {},
                    requestPreloadChapter = {}, autoScroll = false, autoScrollSpeed = 0,
                )
            }
        }
        repeat(25) { rule.mainClock.advanceTimeBy(100); Thread.sleep(20) }
        val here = reports.last()
        val decoded = decodes.get()
        reports.clear()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { list.value = if (prepend) withPrevious else without; Snapshot.sendApplyNotifications() }
        repeat(60) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(3) }
        assertTrue(reports.all { it == here }, "moved to $reports")
    }

    @Test fun webtoonLongChapter() = switchChapter(150, 200, 3000, 5750)
    @Test fun webtoonShortChapter() = switchChapter(40, 200, 3000, 5750)
    @Test fun mangaPageLongChapter() = switchChapter(150, 400, 570, 320)
    @Test fun webtoonLongChapterPrepended() = switchChapter(150, 200, 3000, 5750, prepend = true)
}
