/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader.loader

import com.diamondedge.logging.logging
import com.seiko.imageloader.cache.disk.DiskCache
import dev.bunko.core.di.AppScope
import dev.bunko.domain.chapter.service.CachedPages
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.ui.base.ChapterCache
import me.tatarka.inject.annotations.Inject
import okio.BufferedSource
import okio.FileSystem
import okio.ForwardingSource
import okio.IOException
import okio.buffer
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

@AppScope
@Inject
class ChapterPageCache(
    private val cache: ChapterCache,
    private val serverPreferences: ServerPreferences,
) : CachedPages {
    fun has(chapterId: Long, url: String): Boolean = cache.openSnapshot(key(chapterId, url))?.use { true } ?: false

    fun open(chapterId: Long, url: String): BufferedSource? = open(key(chapterId, url))

    override fun read(chapterId: Long, url: String): ByteArray? =
        runCatching { open(chapterId, url)?.use { it.readByteArray() } }
            .onFailure { log.warn(it) { "Cached page $url not read" } }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }

    fun write(chapterId: Long, url: String, bytes: ByteArray) = write(key(chapterId, url), bytes)

    fun remove(chapterId: Long, url: String) {
        cache.remove(key(chapterId, url))
    }

    fun writeList(chapterId: Long, urls: List<String>, now: Long = Clock.System.now().toEpochMilliseconds()) {
        if (urls.isEmpty()) return
        runCatching { write(listKey(chapterId), (listOf(now.toString()) + urls).joinToString("\n").encodeToByteArray()) }
            .onFailure { log.warn(it) { "Page list of $chapterId not kept" } }
    }

    fun readList(chapterId: Long, now: Long = Clock.System.now().toEpochMilliseconds()): PageList? {
        val lines = runCatching { open(listKey(chapterId))?.use { it.readUtf8() } }.getOrNull()?.split("\n") ?: return null
        val keptAt = lines.first().toLongOrNull() ?: return null
        val urls = lines.drop(1).ifEmpty { return null }
        val fresh = (now - keptAt).milliseconds in 0.days..LIST_LIFE
        return PageList(urls, complete = fresh && urls.all { has(chapterId, it) })
    }

    private fun open(key: String): BufferedSource? {
        val snapshot = cache.openSnapshot(key) ?: return null
        return try {
            SnapshotSource(snapshot).buffer()
        } catch (e: IOException) {
            snapshot.close()
            throw e
        }
    }

    private class SnapshotSource(
        private val snapshot: DiskCache.Snapshot,
    ) : ForwardingSource(FileSystem.SYSTEM.source(snapshot.data)) {
        override fun close() = snapshot.use { super.close() }
    }

    private fun write(key: String, bytes: ByteArray) {
        val editor = cache.openEditor(key) ?: throw IOException("Couldn't open cache")
        try {
            FileSystem.SYSTEM.write(editor.data) { write(bytes) }
            editor.commit()
        } catch (e: Exception) {
            editor.abortQuietly()
            throw e
        }
    }

    private fun DiskCache.Editor.abortQuietly() {
        try {
            abort()
        } catch (_: IOException) {
        }
    }

    private fun key(chapterId: Long, url: String) = "${serverPreferences.serverUrl().get()}|$chapterId-$url"

    private fun listKey(chapterId: Long) = key(chapterId, "pages")

    class PageList(val urls: List<String>, val complete: Boolean)

    private companion object {
        val LIST_LIFE = 1.days
        val log = logging()
    }
}
