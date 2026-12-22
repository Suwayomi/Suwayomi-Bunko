/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga.accent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.bunko.core.di.AppScope
import dev.bunko.core.di.ApplicationScope
import dev.bunko.core.lang.throwIfCancellation
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.base.ImageCache
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.ui.base.image.mangaCoverKey
import dev.bunko.ui.base.image.mangaCoverUrl
import dev.bunko.ui.manga.AccentColors
import dev.bunko.ui.manga.accentColors
import dev.bunko.ui.manga.contrastSafeAccent
import dev.bunko.ui.manga.dominantColor
import dev.bunko.uicore.theme.Palette
import dev.bunko.ui.util.system.saveThrottled
import com.diamondedge.logging.logging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import me.tatarka.inject.annotations.Inject
import dev.bunko.domain.manga.service.CachedAccent
import dev.bunko.domain.manga.service.CoverAccentStore

@AppScope
@Inject
class CoverAccents(
    private val imageCache: ImageCache,
    private val serverPreferences: ServerPreferences,
    private val file: CoverAccentStore,
    private val appScope: ApplicationScope,
) {
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val _accents = MutableStateFlow<Map<Long, CachedAccent>>(emptyMap())
    private val requests = Channel<List<Manga>>(Channel.UNLIMITED)
    private val colors = AccentColorMemo()

    init {
        appScope.launch(io) {
            val stored = runCatching { file.load() }.throwIfCancellation()
                .onFailure { log.warn(it) { "Cover accents not loaded" } }
                .getOrDefault(emptyMap())
            _accents.update { stored + it }
            launch { sampleLoop() }
            _accents.saveThrottled(SAVE_GAP, ::persist)
        }
    }

    fun precache(manga: List<Manga>) {
        requests.trySend(manga)
    }

    internal fun accentOf(mangaId: Long): Flow<Int?> = _accents.map { it[mangaId]?.argb }.distinctUntilChanged()

    internal fun accentNow(mangaId: Long): Int? = _accents.value[mangaId]?.argb

    internal fun colorsNow(
        accent: Int,
        background: Int,
        palette: Palette?,
    ): AccentColors? = colors[AccentColorMemo.Key(accent, background, palette)]

    internal suspend fun colors(
        accent: Int,
        background: Int,
        palette: Palette?,
    ): AccentColors {
        val key = AccentColorMemo.Key(accent, background, palette)
        return colors[key] ?: withContext(Dispatchers.Default) {
            val ground = Color(background)
            accentColors(contrastSafeAccent(Color(accent), ground), ground, palette)
        }.also { colors[key] = it }
    }

    internal fun isCurrent(manga: Manga): Boolean = _accents.value[manga.id]?.coverHash == coverHash(manga)

    internal fun record(
        manga: Manga,
        bitmap: Bitmap,
    ) {
        appScope.launch(io) { put(manga, dominantColor(bitmap)?.toArgb()) }
    }

    private fun put(
        manga: Manga,
        argb: Int?,
    ) {
        _accents.update { it + (manga.id to CachedAccent(coverHash(manga), argb)) }
    }

    private suspend fun sampleLoop() {
        val waiting = LinkedHashMap<Long, Manga>()
        while (true) {
            val batch = if (waiting.isEmpty()) requests.receive() else withTimeoutOrNull(RETRY_MS) { requests.receive() }
            batch?.forEach { waiting[it.id] = it }
            waiting.values.toList().forEach { if (sampleCached(it)) waiting.remove(it.id) }
        }
    }

    private suspend fun sampleCached(manga: Manga): Boolean {
        if (manga.thumbnailUrl.isNullOrBlank() || isCurrent(manga)) return true
        val bitmap = runCatching { decodeCached(manga) }.throwIfCancellation()
            .onFailure { log.warn(it) { "Cached cover of ${manga.id} not decoded" } }
            .getOrElse { return true } ?: return false
        put(manga, dominantColor(bitmap)?.toArgb())
        bitmap.recycle()
        delay(SAMPLE_PAUSE_MS)
        return true
    }

    private fun decodeCached(manga: Manga): Bitmap? =
        mangaCoverUrl(serverPreferences.serverUrl().get(), manga)?.let { imageCache.openSnapshot(it.toString()) }?.use { snapshot ->
            val path = snapshot.data.toString()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight) }
            BitmapFactory.decodeFile(path, options) ?: error("unsupported image format")
        }

    private fun persist(accents: Map<Long, CachedAccent>) {
        runCatching { file.save(accents) }.onFailure { log.warn(it) { "Cover accents not saved" } }
    }

    private companion object {
        private val log = logging()
        const val SAMPLE_PAUSE_MS = 25L
        const val RETRY_MS = 30_000L
        val SAVE_GAP = 5.seconds
    }
}

private class AccentColorMemo {
    data class Key(
        val accent: Int,
        val background: Int,
        val palette: Palette?,
    )

    private val kept = object : LinkedHashMap<Key, AccentColors>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, AccentColors>) = size > KEPT
    }

    operator fun get(key: Key): AccentColors? = synchronized(kept) { kept[key] }

    operator fun set(
        key: Key,
        colors: AccentColors,
    ) {
        synchronized(kept) { kept[key] = colors }
    }

    private companion object {
        const val KEPT = 64
    }
}

private fun coverHash(manga: Manga): Int = mangaCoverKey(manga).hashCode()

internal fun sampleSizeFor(
    width: Int,
    height: Int,
    target: Int = 64,
): Int {
    // the long side bounds the allocation; a 100 x 2,000,000 cover must still shrink
    var size = 1
    while (maxOf(width, height) / (size * 2) >= target) size *= 2
    return size
}
