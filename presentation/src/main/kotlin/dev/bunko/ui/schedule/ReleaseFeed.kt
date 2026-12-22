/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.schedule

import androidx.compose.runtime.Immutable
import dev.bunko.domain.schedule.GetRecentReleases
import dev.bunko.domain.schedule.GetReleaseSchedule
import dev.bunko.domain.schedule.ScheduledSeries
import dev.icerock.moko.resources.StringResource
import kotlinx.datetime.LocalDate

@Immutable
data class FeedSection<S, G>(
    val group: G,
    val series: List<S>,
)

interface FeedGroup {
    val title: StringResource
}

interface ReleaseFeed<S, G> where G : Enum<G>, G : FeedGroup {
    suspend fun fetch(
        refresh: Boolean,
        now: Long,
    ): Result<List<S>>

    fun mangaId(series: S): Long

    fun categoryIds(series: S): List<Long>

    fun sections(
        shown: List<S>,
        now: Long,
    ): List<FeedSection<S, G>>

    fun isOn(
        series: S,
        day: LocalDate,
    ): Boolean

    fun week(
        series: List<S>,
        today: LocalDate,
    ): List<WeekDay>

    val expanded: Set<G>
}

class UpcomingFeed(
    private val getReleaseSchedule: GetReleaseSchedule,
) : ReleaseFeed<ScheduledSeries, ScheduleGroup> {
    override suspend fun fetch(
        refresh: Boolean,
        now: Long,
    ) = getReleaseSchedule.await(refresh)

    override fun mangaId(series: ScheduledSeries) = series.manga.id

    override fun categoryIds(series: ScheduledSeries) = series.categoryIds

    override fun sections(
        shown: List<ScheduledSeries>,
        now: Long,
    ) = shown.toSections(now)

    override fun isOn(
        series: ScheduledSeries,
        day: LocalDate,
    ) = series.expectedOn() == day

    override fun week(
        series: List<ScheduledSeries>,
        today: LocalDate,
    ) = series.weekStrip(today)

    override val expanded = setOf(ScheduleGroup.DueSoon, ScheduleGroup.NextWeek, ScheduleGroup.Later)
}

class RecentFeed(
    private val getRecentReleases: GetRecentReleases,
) : ReleaseFeed<RecentSeries, RecentGroup> {
    override suspend fun fetch(
        refresh: Boolean,
        now: Long,
    ) = getRecentReleases.await().map { history -> history.map { it.toRecentSeries(now) } }

    override fun mangaId(series: RecentSeries) = series.manga.id

    override fun categoryIds(series: RecentSeries) = series.categoryIds

    override fun sections(
        shown: List<RecentSeries>,
        now: Long,
    ) = shown.toRecentSections(now)

    override fun isOn(
        series: RecentSeries,
        day: LocalDate,
    ) = series.releasedOn(day)

    override fun week(
        series: List<RecentSeries>,
        today: LocalDate,
    ) = series.pastWeekStrip(today)

    override val expanded = setOf(RecentGroup.ThisWeek, RecentGroup.LastWeek, RecentGroup.Earlier)
}
