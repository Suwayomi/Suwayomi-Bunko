/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.image

import android.os.Build
import androidx.compose.ui.graphics.ImageBitmapConfig
import dev.bunko.domain.download.model.DownloadManga
import dev.bunko.domain.extension.model.Extension
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.server.Http
import dev.bunko.domain.server.ExternalHttp
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.source.model.Source
import dev.bunko.ui.base.ImageCache
import dev.bunko.uicore.image.BitmapBudget
import dev.bunko.uicore.vm.ContextWrapper
import com.seiko.imageloader.Bitmap
import com.seiko.imageloader.ImageLoader
import com.seiko.imageloader.cache.disk.DiskCache
import com.seiko.imageloader.cache.memory.MemoryCacheBuilder
import com.seiko.imageloader.cache.memory.MemoryKey
import com.seiko.imageloader.component.ComponentRegistryBuilder
import com.seiko.imageloader.component.fetcher.MokoResourceFetcher
import com.seiko.imageloader.component.keyer.Keyer
import com.seiko.imageloader.component.mapper.Mapper
import com.seiko.imageloader.component.setupDefaultComponents
import com.seiko.imageloader.intercept.bitmapMemoryCacheConfig
import com.seiko.imageloader.option.Options
import com.seiko.imageloader.option.OptionsBuilder
import com.seiko.imageloader.option.androidContext
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import dev.bunko.core.di.ApplicationScope
import dev.bunko.core.prefs.Preference

fun mangaCoverKey(manga: Manga): String = coverKey(manga.id, manga.thumbnailUrl, manga.thumbnailUrlLastFetched)

fun mangaCoverUrl(
    serverUrl: Url,
    manga: Manga,
): Url? = serverImageUrl(serverUrl, manga.thumbnailUrl)

private fun coverKey(
    id: Long,
    thumbnailUrl: String?,
    lastFetched: Long,
) = "$id-$thumbnailUrl-$lastFetched"

private fun serverImageUrl(
    serverUrl: Url,
    path: String?,
): Url? = path?.takeUnless { it.isBlank() }?.let { Url(serverUrl.toString() + it) }

enum class DiskCacheFolder(
    val folder: String,
) {
    Images("image_cache"),
    Chapters("chapter_cache"),
}

val CACHE_LIMITS_MB = listOf(100, 200, 300, 500, 1000, 2000, 5000)

fun cacheLimitBytes(megabytes: Int): Long = megabytes.coerceAtLeast(CACHE_LIMITS_MB.first()) * 1_000_000L

@Inject
class ImageLoaderProvider(
    private val http: Http,
    private val externalHttp: ExternalHttp,
    serverPreferences: ServerPreferences,
    private val context: ContextWrapper,
    private val scope: ApplicationScope,
) {
    val serverUrl = serverPreferences.serverUrl().stateIn(scope)

    fun get(imageCache: ImageCache): ImageLoader {
        scope.launch(Dispatchers.IO) { deleteLeakedImageCopies(context.cacheDir) }
        return ImageLoader {
            components {
                add(KtorUrlFetcher.Factory { http.value })
                add(KtorUrlFetcher.ExternalFactory { externalHttp.value })
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(InMemoryDecoderFactory(context))
                register(context, http)
                add(MokoResourceFetcher.Factory())
                add(ServerImageMapper())
                add(ServerImageKeyer())
            }
            options {
                configure(context)
            }
            interceptor {
                diskCache { imageCache }
                bitmapMemoryCacheConfig { configure() }
            }
        }
    }

    inner class ServerImageMapper : Mapper<Url> {
        override fun map(
            data: Any,
            options: Options,
        ): Url? {
            val path = when (data) {
                is Manga -> data.thumbnailUrl
                is DownloadManga -> data.thumbnailUrl
                is Extension -> data.iconUrl
                is Source -> data.iconUrl
                else -> return null
            }
            return serverImageUrl(serverUrl.value, path)
        }
    }

    class ServerImageKeyer : Keyer {
        override fun key(
            data: Any,
            options: Options,
        ): String? =
            when (data) {
                is Manga -> mangaCoverKey(data)
                is DownloadManga -> coverKey(data.id, data.thumbnailUrl, data.thumbnailUrlLastFetched)
                is Extension -> data.iconUrl
                is Source -> data.iconUrl
                else -> null
            }
    }
}

fun OptionsBuilder.configure(contextWrapper: ContextWrapper) {
    imageBitmapConfig = ImageBitmapConfig.Gpu
    androidContext(contextWrapper)
}

fun ComponentRegistryBuilder.register(
    contextWrapper: ContextWrapper,
    http: Http,
) {
    setupDefaultComponents(contextWrapper, httpClient = { http.value })
}

fun limitedDiskCache(
    contextWrapper: ContextWrapper,
    cache: DiskCacheFolder,
    limitMb: Preference<Int>,
    scope: ApplicationScope,
): LimitedDiskCache =
    LimitedDiskCache(cacheLimitBytes(limitMb.get()), limitMb.values().map(::cacheLimitBytes), scope) { bytes ->
        DiskCache(FileSystem.SYSTEM) {
            directory(contextWrapper.cacheDir.toOkioPath() / cache.folder)
            maxSizeBytes(bytes)
        }
    }

fun MemoryCacheBuilder<MemoryKey, Bitmap>.configure() {
    maxSize(BitmapBudget.cacheBytes)
}
