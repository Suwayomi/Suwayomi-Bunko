/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.reader

import dev.bunko.domain.server.ServerRejectedException
import dev.bunko.domain.server.ServerUnauthorizedException
import java.net.ConnectException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderFailureTest {
    @Test
    fun aRejectionCarriesTheServersReason() {
        assertEquals("Refresh manga", ServerRejectedException("Refresh manga").toReaderFailure().detail)
        assertEquals("Refresh manga", IllegalStateException("wrapped", ServerRejectedException("Refresh manga")).toReaderFailure().detail)
    }

    @Test
    fun otherFailuresHaveNoReason() {
        assertNull(ConnectException("refused").toReaderFailure().detail)
        assertNull(ServerUnauthorizedException("Unauthorized").toReaderFailure().detail)
        assertNull(IllegalStateException("boom").toReaderFailure().detail)
    }

    @Test
    fun aMissingSourceExplainsARejection() {
        assertEquals(ReaderFailure.SourceMissing, ServerRejectedException("No source").toReaderFailure(sourceMissing = true))
    }
}
