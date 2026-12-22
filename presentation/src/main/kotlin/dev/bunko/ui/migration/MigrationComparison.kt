/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunko.domain.chapter.model.formatChapterNumber
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.localDateOf
import dev.bunko.ui.base.relativeDate
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.components.SkeletonBlock
import dev.bunko.uicore.components.SkeletonHost
import dev.bunko.uicore.resources.stringResource

private const val NO_VALUE = "–"

@Composable
fun MigrationComparison(
    fromSource: String,
    toSource: String,
    from: ChapterSummary,
    to: ChapterSummary,
    onPreview: () -> Unit,
) {
    val current = from as? ChapterSummary.Loaded
    val target = to as? ChapterSummary.Loaded
    val fewer = current != null && target != null && target.count < current.count
    val behind = current?.latestNumber != null && target?.latestNumber != null && target.latestNumber < current.latestNumber

    Column(DialogContentPadding.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CompareRow(label = null) {
            Header(stringResource(MR.strings.migrate_compare_current), fromSource)
            Header(stringResource(MR.strings.migrate_compare_target), toSource)
        }
        CompareRow(stringResource(MR.strings.migrate_compare_chapters)) {
            SummaryCell(from, worse = false) { it.count.toString() }
            SummaryCell(to, worse = fewer) { it.count.toString() }
        }
        CompareRow(stringResource(MR.strings.migrate_compare_latest)) {
            SummaryCell(from, worse = false) { it.latestNumber?.let(::formatChapterNumber) }
            SummaryCell(to, worse = behind) { it.latestNumber?.let(::formatChapterNumber) }
        }
        CompareRow(stringResource(MR.strings.migrate_compare_uploaded)) {
            SummaryCell(from, worse = false) { summary -> summary.latestUpload?.let { relativeDate(localDateOf(it)) } }
            SummaryCell(to, worse = false) { summary -> summary.latestUpload?.let { relativeDate(localDateOf(it)) } }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val note = when {
            to is ChapterSummary.Failed -> stringResource(MR.strings.migrate_compare_failed)
            behind -> stringResource(MR.strings.migrate_compare_behind)
            fewer -> stringResource(MR.strings.migrate_compare_fewer)
            else -> null
        }
        Text(
            note.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onPreview, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
            Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Text(stringResource(MR.strings.migrate_preview), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
    }
}

@Composable
private fun CompareRow(
    label: String?,
    cells: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label.orEmpty(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.8f),
        )
        cells()
    }
}

@Composable
private fun RowScope.Header(
    label: String,
    source: String,
) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            source,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RowScope.SummaryCell(
    summary: ChapterSummary,
    worse: Boolean,
    value: @Composable (ChapterSummary.Loaded) -> String?,
) {
    LoadStateCrossfade(summary, Modifier.weight(1f)) { state ->
        when (state) {
            ChapterSummary.Loading -> Box(contentAlignment = Alignment.CenterStart) {
                Text("")
                SkeletonHost(Modifier.fillMaxWidth(0.6f), fadeOut = false) {
                    SkeletonBlock(Modifier.fillMaxWidth().height(12.dp))
                }
            }
            ChapterSummary.Failed -> Text(NO_VALUE)
            is ChapterSummary.Loaded -> Text(
                value(state) ?: NO_VALUE,
                color = if (worse) MaterialTheme.colorScheme.error else Color.Unspecified,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
