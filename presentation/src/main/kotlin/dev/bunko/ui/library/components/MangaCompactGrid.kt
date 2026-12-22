/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunko.uicore.theme.Contrast
import dev.bunko.uicore.theme.color
import dev.bunko.uicore.theme.lab
import dev.bunko.domain.manga.model.Manga
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.image.ImageLoaderImage

@Composable
internal fun LibraryMangaCompactGridItem(
    modifier: Modifier,
    manga: Manga,
    titleLook: CoverTitleLook,
    selected: Boolean,
    badges: LibraryBadges,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(mangaAspectRatio) then modifier then Modifier.libraryCoverFrame(selected),
    ) {
        ImageLoaderImage(
            manga,
            manga.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
        )
        Box(
            modifier = Modifier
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
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        LibraryMangaBadges(
            modifier = Modifier.padding(4.dp),
            manga = manga,
            badges = badges,
        )
    }
}

@Immutable
internal class CoverTitleLook(
    val scrim: Brush,
    val style: TextStyle,
)

@Composable
internal fun rememberCoverTitleLook(): CoverTitleLook {
    val colors = MaterialTheme.colorScheme
    val scrim = colors.scrim
    val onSurface = colors.onSurface
    val inverseOnSurface = colors.inverseOnSurface
    val label = MaterialTheme.typography.labelMedium
    return remember(scrim, onSurface, inverseOnSurface, label) {
        CoverTitleLook(
            scrim = Brush.verticalGradient(0f to Color.Transparent, 1f to scrim.copy(alpha = 0.67f)),
            style = label.copy(
                color = Contrast.ink(scrim.lab(), listOf(onSurface.lab(), inverseOnSurface.lab())).color(),
                shadow = Shadow(color = scrim, blurRadius = 4f),
            ),
        )
    }
}
