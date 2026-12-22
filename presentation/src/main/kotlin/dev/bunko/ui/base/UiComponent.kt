/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.ui.settings.tracking.TrackerOAuth
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.compositionLocalOf
import dev.bunko.core.di.AppScope
import dev.bunko.core.di.ApplicationScope
import dev.bunko.ui.ViewModelComponent
import dev.bunko.ui.reader.LocalReaderIntents
import dev.bunko.ui.reader.ReaderIntents
import dev.bunko.ui.reader.loader.ChapterPageCache
import dev.bunko.domain.chapter.service.CachedPages
import dev.bunko.domain.offline.service.OfflineChapterStore
import dev.bunko.ui.base.image.ImageLoaderProvider
import dev.bunko.ui.base.image.DiskCacheFolder
import dev.bunko.ui.base.image.LimitedDiskCache
import dev.bunko.ui.base.image.limitedDiskCache
import dev.bunko.uicore.vm.ContextWrapper
import com.seiko.imageloader.ImageLoader
import com.seiko.imageloader.LocalImageLoader
import me.tatarka.inject.annotations.Provides

typealias ImageCache = LimitedDiskCache

typealias ChapterCache = LimitedDiskCache

interface UiComponent {
    val imageLoader: ImageLoader

    val contextWrapper: ContextWrapper

    val hooks: Array<ProvidedValue<out Any?>>

    val imageCache: ImageCache

    val chapterCache: ChapterCache

    val trackerOAuth: TrackerOAuth

    val readerIntents: ReaderIntents

    @AppScope
    @Provides
    fun imageLoaderFactory(
        imageLoaderProvider: ImageLoaderProvider,
        imageCache: ImageCache,
    ): ImageLoader = imageLoaderProvider.get(imageCache)

    @AppScope
    @Provides
    fun imageCacheFactory(
        uiPreferences: UiPreferences,
        scope: ApplicationScope,
    ): ImageCache = limitedDiskCache(contextWrapper, DiskCacheFolder.Images, uiPreferences.imageCacheLimit(), scope)

    @AppScope
    @Provides
    fun chapterCacheFactory(
        uiPreferences: UiPreferences,
        scope: ApplicationScope,
    ): ChapterCache = limitedDiskCache(contextWrapper, DiskCacheFolder.Chapters, uiPreferences.chapterCacheLimit(), scope)

    @Provides
    fun cachedPages(cache: ChapterPageCache): CachedPages = cache

    @Provides
    fun getHooks(viewModelComponent: ViewModelComponent) =
        arrayOf(
            LocalViewModels provides viewModelComponent,
            LocalImageLoader provides imageLoader,
            LocalReaderIntents provides readerIntents,
        )
}

val LocalViewModels =
    compositionLocalOf<ViewModelComponent> { throw IllegalArgumentException("ViewModelComponent not found") }
