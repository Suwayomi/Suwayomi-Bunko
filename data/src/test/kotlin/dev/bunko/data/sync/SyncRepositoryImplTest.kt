/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.sync

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.domain.sync.model.StartSyncResult
import dev.bunko.domain.sync.model.SyncSettings
import dev.bunko.domain.sync.model.SyncState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

class SyncRepositoryImplTest {
    private val sent = mutableListOf<String>()

    private fun answering(body: String): SyncRepositoryImpl {
        val engine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                sent += Buffer().also { request.body?.writeTo(it) }.readUtf8()
                return HttpResponse.Builder(200).addHeader("Content-Type", "application/json").body(body.encodeUtf8()).build()
            }

            override fun close() = Unit
        }
        return SyncRepositoryImpl(MutableStateFlow(ApolloClient.Builder().serverUrl("http://server.test/api/graphql").httpEngine(engine).build()))
    }

    private val saved = SyncSettings(
        enabled = false,
        host = "http://sync.test",
        apiKey = "key",
        interval = Duration.ZERO,
        manga = true,
        chapters = true,
        categories = true,
        history = true,
        tracking = true,
    )

    @Test
    fun aChangeSendsOnlyTheFieldsThatDiffer() {
        val after = runBlocking {
            answering("""{"data": {"setSettings": {"__typename": "SetSettingsPayload", "settings": $SETTINGS}}}""").setSettings(saved, saved.copy(enabled = true, interval = 6.hours))
        }
        assertTrue(sent.single().contains("\"syncYomiEnabled\":true"), sent.single())
        assertTrue(sent.single().contains("\"syncInterval\":\"PT6H\""), sent.single())
        assertFalse(sent.single().contains("\"syncYomiApiKey\":"), sent.single())
        assertFalse(sent.single().contains("\"syncDataManga\":"), sent.single())
        assertEquals(saved.copy(enabled = true, interval = 6.hours), after)
    }

    @Test
    fun aServerThatNeverSyncedHasNoStatus() {
        assertNull(runBlocking { answering("""{"data": {"lastSyncStatus": null}}""").lastStatus() })
    }

    @Test
    fun aFailedSyncCarriesItsReason() {
        val status = runBlocking {
            answering("""{"data": {"lastSyncStatus": {"__typename": "SyncStatus", "state": "ERROR", "startDate": "1000", "endDate": "2000", "errorMessage": "refused"}}}""").lastStatus()
        }!!
        assertEquals(SyncState.ERROR, status.state)
        assertEquals(2000L, status.endDate)
        assertEquals("refused", status.errorMessage)
        assertFalse(status.isRunning)
    }

    @Test
    fun startingWhileOffIsReported() {
        val result = runBlocking { answering("""{"data": {"startSync": {"__typename": "StartSyncPayload", "result": "SYNC_DISABLED"}}}""").start() }
        assertEquals(StartSyncResult.SYNC_DISABLED, result)
    }

    private companion object {
        const val SETTINGS = """{"__typename": "SettingsType", "syncYomiEnabled": true, "syncYomiHost": "http://sync.test", "syncYomiApiKey": "key", "syncInterval": "PT6H", "syncDataManga": true, "syncDataChapters": true, "syncDataCategories": true, "syncDataHistory": true, "syncDataTracking": true}"""
    }
}
