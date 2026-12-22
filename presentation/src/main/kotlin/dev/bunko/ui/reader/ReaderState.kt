/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.ui.reader.model.Navigation
import dev.bunko.ui.reader.model.ReaderChapter
import dev.bunko.ui.reader.model.ReaderItem
import dev.bunko.ui.reader.model.ReaderPage
import kotlinx.collections.immutable.ImmutableList

@Stable
data class ReaderChapters(
    val previous: ReaderChapter?,
    val chapter: ReaderChapter?,
    val next: ReaderChapter?,
    val pages: ImmutableList<ReaderItem>,
)

@Immutable
data class ViewerSettings(
    val continuous: Boolean,
    val direction: Direction,
    val padding: Int,
    val imageScale: ImageScale,
    val fitSize: Boolean,
    val maxSize: Int,
    val navigationMode: NavigationMode,
    val tappingInvertMode: TappingInvertMode,
)

@Immutable
data class ReaderHudState(
    val mangaTitle: String,
    val readerModes: ImmutableList<String>,
    val seriesReaderMode: String,
    val seriesOrientation: OrientationLock?,
    val menuOpen: Boolean,
    val volumeKeys: Boolean,
    val volumeKeysInverted: Boolean,
    val dimmer: Float,
    val autoScroll: Boolean,
    val autoScrollSpeed: Int,
    val background: ReaderBackground,
    val showPageNumber: Boolean,
    val incognito: Boolean,
)

interface ReaderPageActions {
    fun retry(page: ReaderPage)

    fun progress(page: ReaderItem)

    fun updateLastPageReadOffset(offset: Int)

    fun requestPreloadChapter(chapter: ReaderChapter)
}

interface ReaderActions : ReaderPageActions {
    fun navigate(navigationRegion: Navigation): Boolean

    fun navigate(page: Int)

    fun prevChapter()

    fun nextChapter()

    fun setMangaReaderMode(mode: String)

    fun setImageScale(scale: ImageScale)

    fun setSeriesOrientation(lock: OrientationLock)

    fun setVolumeKeys(enabled: Boolean)

    fun setShowPageNumber(enabled: Boolean)

    fun setDimmer(alpha: Float)

    fun setAutoScroll(enabled: Boolean)

    fun setAutoScrollSpeed(dpPerSecond: Int)

    fun setBackground(background: ReaderBackground)
}
