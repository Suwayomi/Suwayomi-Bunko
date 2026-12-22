/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.track

import dev.bunko.domain.server.ServerRejectedException
import dev.bunko.domain.track.interactor.TrackerSessionExpired
import dev.bunko.domain.track.interactor.TrackerSessions
import dev.bunko.domain.track.interactor.Tracking
import dev.bunko.domain.track.model.TrackRecord
import dev.bunko.domain.track.model.TrackSearch
import dev.bunko.domain.track.model.TrackUpdate
import dev.bunko.domain.track.model.Tracker
import dev.bunko.domain.track.service.TrackRepository
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class TrackerSessionsTest {
    private class FakeRepository(var tokenExpired: Boolean = false, var searchError: String? = null) : TrackRepository {
        val loggedOut = mutableListOf<Int>()

        override suspend fun trackers() =
            listOf(Tracker(1, "MyAnimeList", "", isLoggedIn = 1 !in loggedOut, isTokenExpired = tokenExpired, authUrl = null, scores = emptyList(), statuses = emptyList(), supportsTrackDeletion = true))

        override suspend fun search(trackerId: Int, query: String): List<TrackSearch> =
            searchError?.let { throw ServerRejectedException(it) } ?: emptyList()

        override suspend fun logout(trackerId: Int) {
            loggedOut += trackerId
        }

        override suspend fun loginCredentials(trackerId: Int, username: String, password: String): Boolean {
            loggedOut -= trackerId
            return true
        }

        override suspend fun records(mangaId: Long): List<TrackRecord> = emptyList()
        override suspend fun bind(mangaId: Long, trackerId: Int, remoteId: Long): TrackRecord = error("unused")
        override suspend fun update(recordId: Int, update: TrackUpdate): TrackRecord? = null
        override suspend fun syncProgress(mangaId: Long) = Unit
        override suspend fun unbind(recordId: Int, deleteRemote: Boolean) = Unit
        override suspend fun loginOAuth(trackerId: Int, callbackUrl: String): Boolean = true
    }

    @Test
    fun everyDeadLoginTextIsARejection() {
        listOf(
            "HTTP error 401",
            "MAL: Login has expired",
            "MAL: Failed to refresh account token",
            "Token is expired, re-logging required",
            "Token refresh failed",
        ).forEach { assertTrue(TrackerSessions.isRejection(ServerRejectedException(it)), it) }
        assertFalse(TrackerSessions.isRejection(ServerRejectedException("HTTP error 500")))
    }

    @Test
    fun aDeadLoginFoundByACallLogsTheTrackerOut() = runTest {
        val repository = FakeRepository(searchError = "java.io.IOException: MAL: Login has expired")
        val tracking = Tracking(repository, TrackerSessions())
        assertIs<TrackerSessionExpired>(tracking.search(1, "x").exceptionOrNull())
        assertEquals(listOf(1), repository.loggedOut)
        assertFalse(tracking.trackers().getOrThrow().single().isLoggedIn)
        tracking.loginCredentials(1, "u", "p")
        assertTrue(tracking.trackers().getOrThrow().single().isLoggedIn)
    }

    @Test
    fun aTrackerTheServerReportsExpiredIsLoggedOut() = runTest {
        val repository = FakeRepository(tokenExpired = true)
        val shown = Tracking(repository, TrackerSessions()).trackers().getOrThrow().single()
        assertFalse(shown.isLoggedIn)
        assertFalse(shown.isTokenExpired)
        assertEquals(listOf(1), repository.loggedOut)
    }

    @Test
    fun anotherFailureLeavesTheLoginAlone() = runTest {
        val repository = FakeRepository(searchError = "HTTP error 500")
        val tracking = Tracking(repository, TrackerSessions())
        assertFalse(tracking.search(1, "x").exceptionOrNull() is TrackerSessionExpired)
        assertTrue(repository.loggedOut.isEmpty())
    }
}
