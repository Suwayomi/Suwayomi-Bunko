/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import androidx.compose.runtime.Immutable
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.schedule.QUIET_AFTER
import dev.bunko.domain.schedule.ReleaseHistory
import dev.bunko.domain.schedule.isFinished
import dev.bunko.i18n.MR
import dev.bunko.ui.base.localDateOf
import dev.icerock.moko.resources.StringResource
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

enum class RecentGroup(
    val title: StringResource,
) {
    ThisWeek(MR.strings.recent_this_week),
    LastWeek(MR.strings.recent_last_week),
    Earlier(MR.strings.recent_earlier),
    Quiet(MR.strings.recent_quiet),
    Finished(MR.strings.schedule_ended),
    Undated(MR.strings.recent_undated),
}

@Immutable
data class RecentSeries(
    val manga: Manga,
    val categoryIds: List<Long>,
    val uploads: List<Long>,
    val latestUpload: Long?,
)

@Immutable
data class RecentSection(
    val group: RecentGroup,
    val series: List<RecentSeries>,
)

private const val DAY_MS = 24L * 60 * 60 * 1000
private const val WEEK_MS = 7 * DAY_MS

fun ReleaseHistory.toRecentSeries(now: Long): RecentSeries =
    RecentSeries(
        manga = manga,
        categoryIds = categoryIds,
        uploads = uploadDates.filter { it in 1..now }.sortedDescending(),
        latestUpload = latestUpload?.takeIf { it <= now } ?: uploadDates.filter { it in 1..now }.maxOrNull(),
    )

fun RecentSeries.group(now: Long): RecentGroup {
    val latest = latestUpload ?: return RecentGroup.Undated
    return when {
        now - latest < WEEK_MS -> RecentGroup.ThisWeek
        now - latest < 2 * WEEK_MS -> RecentGroup.LastWeek
        now - latest < QUIET_AFTER.inWholeMilliseconds -> RecentGroup.Earlier
        manga.status.isFinished -> RecentGroup.Finished
        else -> RecentGroup.Quiet
    }
}

fun List<RecentSeries>.toRecentSections(now: Long): List<RecentSection> =
    groupBy { it.group(now) }
        .map { (group, series) -> RecentSection(group, series.sortedWith(recentOrder)) }
        .sortedBy { it.group.ordinal }

fun RecentSeries.releasedOn(day: LocalDate): Boolean = uploads.any { localDateOf(it) == day }

fun List<RecentSeries>.pastWeekStrip(today: LocalDate): List<WeekDay> {
    val perDay = flatMap { series -> series.uploads.map(::localDateOf).distinct() }.groupingBy { it }.eachCount()
    return (0 until WEEK_DAYS).map { offset ->
        val date = today.minus(DatePeriod(days = offset))
        WeekDay(date, perDay[date] ?: 0)
    }
}

private val recentOrder = compareByDescending<RecentSeries> { it.latestUpload ?: Long.MIN_VALUE }
    .thenBy { it.manga.title.lowercase() }
