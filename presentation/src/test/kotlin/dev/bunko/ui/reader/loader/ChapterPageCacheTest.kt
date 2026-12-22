/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.loader

import com.seiko.imageloader.cache.disk.DiskCache
import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.domain.server.service.ServerPreferences
import io.ktor.http.Url
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import dev.bunko.ui.base.image.LimitedDiskCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class ChapterPageCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val servers = ServerPreferences(PreferenceStoreFactory(RuntimeEnvironment.getApplication()).create("server"))

    private val scope = CoroutineScope(SupervisorJob())

    @After
    fun stop() = scope.cancel()

    private fun disk(
        limit: Long = 1_000_000,
        limits: Flow<Long> = flowOf(limit),
    ) = LimitedDiskCache(limit, limits, scope) { bytes ->
        DiskCache(FileSystem.SYSTEM) {
            directory(folder.root.toOkioPath() / "pages")
            maxSizeBytes(bytes)
        }
    }

    private fun LimitedDiskCache.awaitLimit(bytes: Long) = runBlocking { withTimeout(5.seconds) { appliedLimit.first { it == bytes } } }

    @Test
    fun `a lower limit trims the cache at once and keeps the newest pages`() {
        val limits = MutableStateFlow(100_000L)
        val disk = disk(limits.value, limits)
        val pages = ChapterPageCache(disk, servers)
        disk.awaitLimit(100_000)
        repeat(20) { pages.write(it.toLong(), urls[0], ByteArray(1_000)) }
        val opened = pages.open(0, urls[0])!!
        limits.value = 10_000
        disk.awaitLimit(10_000)
        assertTrue(disk.size <= 10_000, "${disk.size}")
        assertTrue(pages.has(19, urls[0]))
        assertFalse(pages.has(1, urls[0]))
        opened.close()
        limits.value = 50_000
        disk.awaitLimit(50_000)
        repeat(20) { pages.write(100L + it, urls[0], ByteArray(1_000)) }
        assertTrue(pages.has(19, urls[0]))
        assertTrue(pages.has(119, urls[0]))
    }

    @Test
    fun `a cache left larger by an older version is trimmed on start`() {
        val before = disk(limit = 100_000)
        before.awaitLimit(100_000)
        ChapterPageCache(before, servers).let { pages -> repeat(20) { pages.write(it.toLong(), urls[0], ByteArray(1_000)) } }
        before.shutdown()
        val after = disk(limit = 10_000)
        after.awaitLimit(10_000)
        assertTrue(after.size <= 10_000, "${after.size}")
        assertTrue(ChapterPageCache(after, servers).has(19, urls[0]))
    }

    private val urls = List(3) { "/api/v1/manga/1/chapter/7/page/$it" }

    @Test
    fun `a chapter is complete only while every page is cached and its list is fresh`() {
        val pages = ChapterPageCache(disk(), servers)
        assertNull(pages.readList(7, now = 0))
        pages.writeList(7, urls, now = 0)
        urls.dropLast(1).forEach { pages.write(7, it, byteArrayOf(1)) }
        assertFalse(pages.readList(7, now = 0)!!.complete)

        pages.write(7, urls.last(), byteArrayOf(1))
        val kept = pages.readList(7, now = 23.hours.inWholeMilliseconds)!!
        assertEquals(urls, kept.urls)
        assertTrue(kept.complete)

        val old = pages.readList(7, now = 25.hours.inWholeMilliseconds)!!
        assertEquals(urls, old.urls)
        assertFalse(old.complete)
        assertFalse(pages.readList(7, now = -1)!!.complete)
    }

    @Test
    fun `pages of one server are not shown for another`() {
        val pages = ChapterPageCache(disk(), servers)
        servers.serverUrl().set(Url("http://one"))
        pages.write(7, urls[0], byteArrayOf(1, 2))
        assertContentEquals(byteArrayOf(1, 2), pages.read(7, urls[0]))
        servers.serverUrl().set(Url("http://two"))
        assertNull(pages.read(7, urls[0]))
    }

    @Test
    fun `an opened page is released when its source closes`() {
        val pages = ChapterPageCache(disk(), servers)
        pages.write(7, urls[0], byteArrayOf(3))
        pages.open(7, urls[0])!!.close()
        pages.remove(7, urls[0])
        pages.write(7, urls[0], byteArrayOf(4))
        assertContentEquals(byteArrayOf(4), pages.read(7, urls[0]))
    }

    @Test
    fun `the cache stays under its limit`() {
        val disk = disk(limit = 10_000)
        val pages = ChapterPageCache(disk, servers)
        repeat(60) { pages.write(it.toLong(), urls[0], ByteArray(1_000)) }
        val deadline = System.nanoTime() + 5_000_000_000
        while (disk.size > 10_000 && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(disk.size <= 10_000, "${disk.size}")
        assertTrue(pages.has(59, urls[0]))
        assertFalse(pages.has(0, urls[0]))
    }
}
