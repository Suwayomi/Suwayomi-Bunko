/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.discord.model

import kotlinx.serialization.Serializable

@Serializable
enum class DiscordStatus(
    val wire: String,
) {
    Online("online"),
    Idle("idle"),
    Dnd("dnd"),
}

data class ReadingActivity(
    val mangaId: Long,
    val mangaTitle: String,
    val chapterName: String,
    val chapterNumber: Float,
    val startedAt: Long,
)
