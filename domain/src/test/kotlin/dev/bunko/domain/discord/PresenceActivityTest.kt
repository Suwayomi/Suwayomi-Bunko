/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.discord

import dev.bunko.domain.discord.model.ReadingActivity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PresenceActivityTest {
    private val labels = PresenceLabels(appName = "Bunko", browsing = "Browsing the library", chapter = { "Chapter $it" })
    private val all = PresenceOptions(showChapter = true, showTimestamp = true)

    private fun reading(title: String, number: Float = 1f, name: String = "Extra") =
        ReadingActivity(mangaId = 4, mangaTitle = title, chapterName = name, chapterNumber = number, startedAt = 1000)

    @Test
    fun aLongTitleIsCutInsideDiscordsLimit() {
        val activity = presenceActivity(reading("a".repeat(200)), null, 5, labels, all, null)
        val details = activity.details!!
        assertEquals(DISCORD_TEXT_MAX, details.codePointCount(0, details.length))
        assertTrue(details.endsWith("…"))
        assertEquals(details, activity.name)
        assertEquals(details, activity.assets?.largeText)
    }

    @Test
    fun textIsCountedInCodePoints() {
        val fits = "竜".repeat(128)
        assertEquals(fits, discordText(fits))
        assertEquals("竜".repeat(127) + "…", discordText("竜".repeat(129)))
        val wide = "𠀋".repeat(128)
        assertEquals(256, wide.length)
        assertEquals(wide, discordText(wide))
        assertEquals("𠀋".repeat(127) + "…", discordText("𠀋".repeat(129)))
    }

    @Test
    fun aLineUnderDiscordsMinimumIsLeftOut() {
        val activity = presenceActivity(reading("K", 2f), null, 5, labels, all, null)
        assertNull(activity.details)
        assertNull(activity.assets?.largeText)
        assertEquals("Bunko", activity.name)
        assertEquals("Chapter 2", activity.state)
        assertEquals("ok", discordText("ok"))
        assertNull(discordText(" x "))
        assertNull(discordText(""))
        assertNull(presenceActivity(reading("Iron Petal", -1f, name = ""), null, 5, labels, all, null).state)
    }

    @Test
    fun aCutDropsTheSpaceBeforeTheEllipsis() {
        assertEquals("a".repeat(126) + "…", discordText("a".repeat(126) + " " + "b".repeat(20)))
    }

    @Test
    fun shortTitlesAreUnchanged() {
        val activity = presenceActivity(reading("Iron Petal", 12f), "https://c/x.jpg", 5, labels, all, null)
        assertEquals("Iron Petal", activity.name)
        assertEquals("Iron Petal", activity.details)
        assertEquals("Chapter 12", activity.state)
        assertEquals("https://c/x.jpg", activity.assets?.largeImage)
    }
}
