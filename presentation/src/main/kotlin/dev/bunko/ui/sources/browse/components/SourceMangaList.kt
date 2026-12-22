/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.library.components.libraryCoverFrame
import dev.bunko.uicore.components.MangaListItem
import dev.bunko.uicore.components.MangaListItemImage
import dev.bunko.uicore.components.MangaListItemTitle
import dev.bunko.uicore.components.mangaAspectRatio

@Composable
internal fun SourceMangaListItem(
    modifier: Modifier,
    manga: Manga,
) {
    MangaListItem(
        modifier = modifier then Modifier
            .requiredHeight(64.dp)
            .padding(horizontal = 16.dp),
    ) {
        MangaListItemImage(
            modifier = Modifier
                .height(48.dp)
                .aspectRatio(mangaAspectRatio)
                .libraryCoverFrame()
                .alpha(if (manga.inLibrary) InLibraryCoverAlpha else 1f),
            data = manga,
            contentDescription = manga.title,
        )
        MangaListItemTitle(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            text = manga.title,
        )
        SourceMangaBadges(manga.inLibrary)
    }
}
