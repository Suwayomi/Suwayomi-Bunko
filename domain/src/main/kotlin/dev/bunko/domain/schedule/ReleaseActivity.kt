/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.schedule

import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaStatus
import kotlin.time.Duration.Companion.days

val QUIET_AFTER = 30.days

private val finishedStatuses = setOf(
    MangaStatus.COMPLETED,
    MangaStatus.PUBLISHING_FINISHED,
    MangaStatus.CANCELLED,
    MangaStatus.ON_HIATUS,
)

val MangaStatus.isFinished: Boolean get() = this in finishedStatuses

fun Manga.quietDays(
    latestUpload: Long?,
    now: Long,
): Int? {
    if (status.isFinished || latestUpload == null || latestUpload <= 0) return null
    val quiet = now - latestUpload
    return if (quiet >= QUIET_AFTER.inWholeMilliseconds) (quiet / 1.days.inWholeMilliseconds).toInt() else null
}
