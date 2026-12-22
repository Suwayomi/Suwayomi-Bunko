/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data

import dev.bunko.data.chapter.decodeProgress
import dev.bunko.data.chapter.encode
import dev.bunko.data.manga.decodeAccents
import dev.bunko.data.manga.encodeAccents
import dev.bunko.data.offline.decodeOfflineMeta
import dev.bunko.data.offline.encode
import dev.bunko.data.schedule.decodeStatuses
import dev.bunko.data.schedule.encodeStatuses
import dev.bunko.domain.chapter.model.ChapterProgress
import dev.bunko.domain.manga.service.CachedAccent
import dev.bunko.domain.schedule.AniListStatus
import dev.bunko.domain.schedule.StoredStatus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredFormatsTest {
    @Test
    fun `AniList status file`() {
        val text = "12 Releasing 1700000000000\n13 - 5\n14 NotYetReleased 6"
        val expected = mapOf(
            12L to StoredStatus(AniListStatus.Releasing, 1_700_000_000_000),
            13L to StoredStatus(null, 5),
            14L to StoredStatus(AniListStatus.NotYetReleased, 6),
        )
        assertEquals(expected, decodeStatuses(text))
        assertEquals(text, encodeStatuses(expected))
        assertEquals(emptyMap(), decodeStatuses("12 Unknown 5\nbroken\n\n1 2"))
    }

    @Test
    fun `reader progress line`() {
        val progress = decodeProgress("7\t3\ttrue\t11\t")!!
        assertEquals(ChapterProgress(7, 3, read = true, lastPageRead = 11, pageOffset = null), progress)
        assertEquals("7\t3\ttrue\t11\t", progress.encode())
        assertNull(decodeProgress("7\t3\ttrue"))
    }

    @Test
    fun `cover accent file`() {
        val text = "12 -1234 ff336699\n13 99 -"
        val expected = mapOf(12L to CachedAccent(-1234, 0xFF336699.toInt()), 13L to CachedAccent(99, null))
        assertEquals(expected, decodeAccents(text))
        assertEquals(text, encodeAccents(expected))
        assertEquals(emptyMap(), decodeAccents("12 x ff\n13 1 zz\nbroken"))
    }

    @Test
    fun `offline chapter meta`() {
        val text = listOf(
            "Title", "24", "7", "/chapter/7", "Chapter 7", "1700000000000", "7.5", "Group", "3", "true", "false", "11", "6",
        ).joinToString("\n")
        val meta = decodeOfflineMeta(text)!!
        assertEquals("Title", meta.mangaTitle)
        assertEquals(24, meta.pageCount)
        with(meta.chapter) {
            assertEquals(7L, id)
            assertEquals("/chapter/7", url)
            assertEquals("Chapter 7", name)
            assertEquals(1_700_000_000_000, uploadDate)
            assertEquals(7.5f, chapterNumber)
            assertEquals("Group", scanlator)
            assertEquals(3L, mangaId)
            assertEquals(true, read)
            assertEquals(false, bookmarked)
            assertEquals(11, lastPageRead)
            assertEquals(6, index)
        }
        assertEquals(text, meta.encode())
        assertNull(decodeOfflineMeta("Title\n24"))
        assertNull(decodeOfflineMeta(text.replace("\n24\n", "\nmany\n")))
    }
}
