/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.category

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.domain.manga.model.MangaMeta
import dev.bunko.domain.manga.model.MangaStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryMangaMappingTest {
    private val answer = """
        {"data":{"category":{"__typename":"CategoryType","id":1,"mangas":{"totalCount":2,"nodes":[
          {"__typename":"MangaType","id":2,"sourceId":"0","url":"Blue Lantern","title":"Blue Lantern",
           "thumbnailUrl":"/api/v1/manga/2/thumbnail","thumbnailUrlLastFetched":"1797159354","initialized":true,
           "inLibrary":true,"status":"ONGOING","chaptersLastFetchedAt":"1797159354","artist":"An Artist","author":null,
           "description":"About it","genre":["Drama"],"realUrl":null,
           "meta":[{"key":"@@bunkoReaderMode","value":"Long%20Strip"},{"key":"@@bunkoOrientation","value":"Portrait"}],
           "inLibraryAt":"1797159354","downloadCount":1,"unreadCount":2,"bookmarkCount":3,"chapters":{"totalCount":4},
           "lastReadChapter":{"__typename":"ChapterType","id":21,"lastReadAt":"1797372560"},"latestReadChapter":{"__typename":"ChapterType","id":22,"lastReadAt":"1797372999"},
           "latestUploadedChapter":{"__typename":"ChapterType","id":23,"uploadDate":"1797159342127"},"latestFetchedChapter":{"__typename":"ChapterType","id":24,"fetchedAt":"1797159354"},
           "source":{"__typename":"SourceType","id":"0","name":"Local source","displayName":"Local source","baseUrl":null,
             "iconUrl":"/api/v1/extension/icon/local","isConfigurable":false,"isNsfw":false,"lang":"localsourcelang",
             "supportsLatest":true}},
          {"__typename":"MangaType","id":7,"sourceId":"0","url":"Gone","title":"Gone","thumbnailUrl":null,
           "thumbnailUrlLastFetched":null,"initialized":false,"inLibrary":false,"status":"UNKNOWN","chaptersLastFetchedAt":null,
           "artist":null,"author":null,"description":null,"genre":[],"realUrl":null,"meta":[],"inLibraryAt":"0",
           "downloadCount":0,"unreadCount":0,"bookmarkCount":0,"chapters":{"totalCount":0},"lastReadChapter":null,
           "latestReadChapter":null,"latestUploadedChapter":null,"latestFetchedChapter":null,"source":null}
        ]}}}}
    """

    private val repository = CategoryRepositoryImpl(
        MutableStateFlow(
            ApolloClient.Builder().serverUrl("http://server.test/api/graphql").httpEngine(
                object : HttpEngine {
                    override suspend fun execute(request: HttpRequest): HttpResponse =
                        HttpResponse.Builder(200).addHeader("Content-Type", "application/json").body(answer.encodeUtf8()).build()

                    override fun close() = Unit
                },
            ).build(),
        ),
    )

    @Test
    fun everyFieldTheLibraryReadsIsMapped() {
        val manga = runBlocking { repository.getMangaFromCategory(1).first() }.single()
        assertEquals(2L, manga.id)
        assertEquals(0L, manga.sourceId)
        assertEquals("Blue Lantern", manga.title)
        assertEquals(1797159354L, manga.thumbnailUrlLastFetched)
        assertEquals(MangaStatus.ONGOING, manga.status)
        assertEquals("An Artist", manga.artist)
        assertEquals("About it", manga.description)
        assertEquals(listOf("Drama"), manga.genre)
        assertEquals(MangaMeta(bunkoReaderMode = "Long%20Strip", orientation = "Portrait"), manga.meta)
        assertEquals(1797159354L, manga.inLibraryAt)
        assertEquals(listOf(1, 2, 3, 4), listOf(manga.downloadCount, manga.unreadCount, manga.bookmarkCount, manga.chapterCount))
        assertEquals(1797372999L, manga.lastReadAt)
        assertEquals(1797159342127L, manga.latestUploadAt)
        assertEquals(1797159354L, manga.latestFetchAt)
        assertEquals("Local source", manga.source?.displayName)
    }
}
