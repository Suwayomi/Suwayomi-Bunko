/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunko.i18n.MR
import dev.bunko.ui.base.localDateOf
import dev.bunko.ui.base.relativeDate
import dev.bunko.ui.library.components.libraryCoverFrame
import dev.bunko.ui.schedule.RecentGroup
import dev.bunko.ui.schedule.RecentSeries
import dev.bunko.ui.schedule.group
import dev.bunko.uicore.components.MangaListItemImage
import dev.bunko.uicore.components.mangaAspectRatio
import dev.bunko.uicore.resources.stringResource

private const val DAY_MS = 24L * 60 * 60 * 1000

@Composable
fun RecentRow(
    series: RecentSeries,
    now: Long,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaListItemImage(
            modifier = Modifier.height(64.dp).aspectRatio(mangaAspectRatio).libraryCoverFrame(),
            data = series.manga,
            contentDescription = series.manga.title,
        )
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = series.manga.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val (headline, color) = headline(series, now)
            Text(headline, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail(series)?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun headline(
    series: RecentSeries,
    now: Long,
): Pair<String, Color> {
    val latest = series.latestUpload ?: return stringResource(MR.strings.schedule_no_dates) to MaterialTheme.colorScheme.onSurfaceVariant
    val date = relativeDate(localDateOf(latest))
    return when (series.group(now)) {
        RecentGroup.Quiet -> stringResource(MR.strings.schedule_stalled, ((now - latest) / DAY_MS).toInt()) to MaterialTheme.colorScheme.tertiary
        RecentGroup.Finished -> stringResource(MR.strings.schedule_last_upload, date) to MaterialTheme.colorScheme.onSurfaceVariant
        else -> stringResource(MR.strings.recent_released, date) to MaterialTheme.colorScheme.primary
    }
}

@Composable
private fun detail(series: RecentSeries): String? {
    val chapters = series.uploads.size.takeIf { it > 0 }?.let { stringResource(MR.plurals.recent_chapters, it, it) }
    val checked = series.manga.chaptersLastFetchedAt
        ?.takeIf { series.uploads.isEmpty() && it > 0 }
        ?.let { stringResource(MR.strings.recent_checked, relativeDate(localDateOf(it * 1000))) }
    return listOfNotNull(chapters, series.manga.source?.displayName, checked).joinToString(" · ").ifEmpty { null }
}
