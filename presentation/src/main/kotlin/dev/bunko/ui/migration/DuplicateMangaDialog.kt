/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunko.domain.manga.model.Manga
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogMessage
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.localDateOf
import dev.bunko.ui.base.relativeDate
import dev.bunko.ui.library.components.libraryCoverFrame
import dev.bunko.ui.library.components.libraryMangaClickable
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.image.ImageLoaderImage
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList

private val DuplicateCardWidth = 112.dp

@Composable
fun DuplicateMangaDialog(
    title: String,
    duplicates: ImmutableList<Manga>,
    onAddAnyway: () -> Unit,
    onMigrate: (Manga) -> Unit,
    onOpen: (Manga) -> Unit,
    onDismiss: () -> Unit,
) {
    if (duplicates.isEmpty()) return
    val state = remember(duplicates) { DialogState(showing = true) }
    val closeThen: (() -> Unit) -> Unit = { action ->
        state.hide()
        onDismiss()
        action()
    }
    AppDialog(
        state = state,
        title = stringResource(MR.strings.duplicate_title),
        confirm = DialogButton(stringResource(MR.strings.duplicate_add_anyway)) { closeThen(onAddAnyway) },
        dismissText = stringResource(MR.strings.action_cancel),
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = DialogContentPadding.padding(bottom = 8.dp),
            )
            DialogMessage(stringResource(MR.strings.duplicate_summary))
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(duplicates, key = { it.id }) { manga ->
                    DuplicateMangaCard(
                        manga = manga,
                        onClick = { closeThen { onMigrate(manga) } },
                        onLongClick = { closeThen { onOpen(manga) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateMangaCard(
    manga: Manga,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        Modifier.width(DuplicateCardWidth)
            .libraryMangaClickable(onClick, onLongClick, clipShape = MaterialTheme.shapes.small),
    ) {
        ImageLoaderImage(
            manga,
            contentDescription = manga.title,
            modifier = Modifier.fillMaxWidth().aspectRatio(mangaAspectRatio).libraryCoverFrame(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
        )
        Column(Modifier.padding(horizontal = 2.dp, vertical = 4.dp)) {
            Text(
                manga.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            manga.source?.displayName?.let {
                DuplicateMangaDetail(it)
            }
            manga.chapterCount?.let { count ->
                DuplicateMangaDetail(stringResource(MR.plurals.manga_num_chapters, count, count))
            }
            manga.latestUploadAt?.takeIf { it > 0 }?.let {
                DuplicateMangaDetail(stringResource(MR.strings.schedule_last_upload, relativeDate(localDateOf(it))))
            }
        }
    }
}

@Composable
private fun DuplicateMangaDetail(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
