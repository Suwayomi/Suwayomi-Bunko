/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.discord

import dev.bunko.domain.discord.model.Activity
import dev.bunko.domain.discord.model.ReadingActivity

data class PresenceLabels(
    val appName: String,
    val browsing: String,
    val chapter: (String) -> String,
)

data class PresenceOptions(
    val showChapter: Boolean,
    val showTimestamp: Boolean,
)

const val APP_ICON_ASSET = "1573034120236368063"

internal const val DISCORD_TEXT_MIN = 2
internal const val DISCORD_TEXT_MAX = 128

fun presenceActivity(
    reading: ReadingActivity?,
    cover: String?,
    browsingSince: Long,
    labels: PresenceLabels,
    options: PresenceOptions,
    applicationId: String?,
): Activity =
    if (reading == null) {
        Activity(
            name = labels.appName,
            type = Activity.TYPE_WATCHING,
            details = discordText(labels.browsing),
            timestamps = Activity.Timestamps(browsingSince).takeIf { options.showTimestamp },
            assets = Activity.Assets(largeImage = APP_ICON_ASSET, largeText = discordText(labels.appName)),
            applicationId = applicationId,
        )
    } else {
        val title = discordText(reading.mangaTitle)
        Activity(
            name = title ?: labels.appName,
            type = Activity.TYPE_WATCHING,
            details = title,
            state = if (options.showChapter) discordText(chapterLabel(reading, labels)) else null,
            timestamps = Activity.Timestamps(reading.startedAt).takeIf { options.showTimestamp },
            assets = Activity.Assets(largeImage = cover ?: APP_ICON_ASSET, largeText = title),
            applicationId = applicationId,
        )
    }

internal fun discordText(text: String): String? {
    val trimmed = text.trim()
    val count = trimmed.codePointCount(0, trimmed.length)
    return when {
        count < DISCORD_TEXT_MIN -> null
        count <= DISCORD_TEXT_MAX -> trimmed
        else -> trimmed.substring(0, trimmed.offsetByCodePoints(0, DISCORD_TEXT_MAX - 1)).trimEnd() + "…"
    }
}

private fun chapterLabel(reading: ReadingActivity, labels: PresenceLabels): String {
    val number = reading.chapterNumber
    return when {
        number < 0f -> reading.chapterName
        number % 1f == 0f -> labels.chapter(number.toInt().toString())
        else -> labels.chapter(number.toString())
    }
}
