/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.discord

import dev.bunko.core.cadence.ANILIST_COVER_RETRY
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class CoverCacheTest {
    private val time = TestTimeSource()
    private val cache = CoverCache(capacity = 2, time = time)

    @Test
    fun `an answer is kept, even "no cover"`() = runTest {
        cache.answer(1, "mp:external/a")
        cache.answer(2, null)
        time += ANILIST_COVER_RETRY * 10

        assertEquals(CoverCache.Cover.Known("mp:external/a"), cache.get(1))
        assertEquals(CoverCache.Cover.Known(null), cache.get(2))
        assertEquals(CoverCache.Cover.Unknown, cache.get(3))
    }

    @Test
    fun `a failed lookup is tried again after the retry time`() = runTest {
        cache.failed(1)
        time += ANILIST_COVER_RETRY - 1.seconds
        assertEquals(CoverCache.Cover.Known(null), cache.get(1))

        time += 1.seconds
        assertEquals(CoverCache.Cover.Unknown, cache.get(1))
    }

    @Test
    fun `the titles used least recently go first`() = runTest {
        cache.answer(1, "a")
        cache.answer(2, "b")
        cache.get(1)
        cache.answer(3, "c")

        assertEquals(CoverCache.Cover.Known("a"), cache.get(1))
        assertEquals(CoverCache.Cover.Unknown, cache.get(2))
        assertEquals(CoverCache.Cover.Known("c"), cache.get(3))
    }
}
