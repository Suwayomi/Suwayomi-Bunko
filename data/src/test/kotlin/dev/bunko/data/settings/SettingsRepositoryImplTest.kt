/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.settings

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.domain.settings.model.AuthMode
import dev.bunko.domain.settings.model.SetSettingsInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsRepositoryImplTest {
    private val sent = mutableListOf<String>()

    private fun answering(body: String): SettingsRepositoryImpl {
        val engine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                sent += Buffer().also { request.body?.writeTo(it) }.readUtf8()
                return HttpResponse.Builder(200).addHeader("Content-Type", "application/json").body(body.encodeUtf8()).build()
            }

            override fun close() = Unit
        }
        return SettingsRepositoryImpl(MutableStateFlow(ApolloClient.Builder().serverUrl("http://server.test/api/graphql").httpEngine(engine).build()))
    }

    @Test
    fun savingAnswersWithTheSavedSettings() {
        val saved = runBlocking { answering(ANSWER).setSettings(SetSettingsInput(maxSourcesInParallel = 7)) }
        assertEquals(1, sent.size)
        assertTrue(sent.single().contains("\"maxSourcesInParallel\":7"), sent.single())
        assertTrue(!sent.single().contains("\"port\""), "only the changed field is sent: ${sent.single()}")
        assertEquals(7, saved.maxSourcesInParallel)
        assertEquals(12.5, saved.globalUpdateInterval)
        assertEquals("saved-ip", saved.ip)
        assertEquals(AuthMode.UI_LOGIN, saved.authMode)
        assertEquals(listOf("https://github.com/a/b"), saved.extensionRepos)
    }

    private companion object {
        const val ANSWER = """{"data": {"setSettings": {"__typename": "SetSettingsPayload", "settings": {"authMode": "UI_LOGIN", "authPassword": "saved-authPassword", "authUsername": "saved-authUsername", "autoDownloadIgnoreReUploads": true, "autoDownloadNewChapters": true, "autoDownloadNewChaptersLimit": 7, "backupInterval": 7, "backupPath": "saved-backupPath", "backupTTL": 7, "backupTime": "saved-backupTime", "databasePassword": "saved-databasePassword", "databaseType": "H2", "databaseUrl": "saved-databaseUrl", "databaseUsername": "saved-databaseUsername", "debugLogsEnabled": true, "downloadAsCbz": true, "downloadConversions": [], "downloadsPath": "saved-downloadsPath", "electronPath": "saved-electronPath", "excludeCompleted": true, "excludeEntryWithUnreadChapters": true, "excludeNotStarted": true, "excludeUnreadChapters": true, "extensionRepos": ["https://github.com/a/b"], "flareSolverrAsResponseFallback": true, "flareSolverrEnabled": true, "flareSolverrSessionName": "saved-flareSolverrSessionName", "flareSolverrSessionTtl": 7, "flareSolverrTimeout": 7, "flareSolverrUrl": "saved-flareSolverrUrl", "globalUpdateInterval": 12.5, "initialOpenInBrowserEnabled": true, "ip": "saved-ip", "jwtAudience": "saved-jwtAudience", "jwtRefreshExpiry": "PT15M", "jwtTokenExpiry": "PT15M", "koreaderSyncChecksumMethod": "BINARY", "koreaderSyncDeviceId": "saved-koreaderSyncDeviceId", "koreaderSyncPercentageTolerance": 12.5, "koreaderSyncServerUrl": "saved-koreaderSyncServerUrl", "koreaderSyncStrategyBackward": "PROMPT", "koreaderSyncStrategyForward": "PROMPT", "koreaderSyncUserkey": "saved-koreaderSyncUserkey", "koreaderSyncUsername": "saved-koreaderSyncUsername", "localSourcePath": "saved-localSourcePath", "maxLogFileSize": "saved-maxLogFileSize", "maxLogFiles": 7, "maxLogFolderSize": "saved-maxLogFolderSize", "maxSourcesInParallel": 7, "opdsChapterSortOrder": "ASC", "opdsEnablePageReadProgress": true, "opdsItemsPerPage": 7, "opdsMarkAsReadOnDownload": true, "opdsShowOnlyDownloadedChapters": true, "opdsShowOnlyUnreadChapters": true, "opdsUseBinaryFileSizes": true, "port": 7, "socksProxyEnabled": true, "socksProxyHost": "saved-socksProxyHost", "socksProxyPassword": "saved-socksProxyPassword", "socksProxyPort": "saved-socksProxyPort", "socksProxyUsername": "saved-socksProxyUsername", "socksProxyVersion": 7, "systemTrayEnabled": true, "updateMangas": true, "webUIChannel": "BUNDLED", "webUIFlavor": "WEBUI", "webUIInterface": "BROWSER", "webUIUpdateCheckInterval": 12.5, "__typename": "SettingsType"}}}}"""
    }
}
