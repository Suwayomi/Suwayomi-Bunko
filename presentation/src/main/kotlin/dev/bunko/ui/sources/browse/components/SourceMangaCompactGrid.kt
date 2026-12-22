/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.components

import dev.bunko.uicore.theme.BunkoShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.library.components.libraryCoverFrame
import dev.bunko.ui.library.components.CoverTitleLook
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.image.ImageLoaderImage

@Composable
internal fun SourceMangaCompactGridItem(
    modifier: Modifier,
    manga: Manga,
    titleLook: CoverTitleLook,
    showTitle: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(mangaAspectRatio) then modifier then Modifier.libraryCoverFrame(),
    ) {
        ImageLoaderImage(
            manga,
            manga.title,
            modifier = Modifier.fillMaxSize().alpha(if (manga.inLibrary) InLibraryCoverAlpha else 1f),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
        )
        if (showTitle) {
            Box(
                modifier = Modifier
                    .clip(BunkoShapes.Badge.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize))
                    .background(titleLook.scrim)
                    .fillMaxHeight(0.33f)
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            )
            Text(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                text = manga.title,
                style = titleLook.style,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SourceMangaBadges(
            inLibrary = manga.inLibrary,
            modifier = Modifier.padding(4.dp),
        )
    }
}
