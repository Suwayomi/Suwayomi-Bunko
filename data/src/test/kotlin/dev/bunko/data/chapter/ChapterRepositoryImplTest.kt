/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.chapter

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChapterRepositoryImplTest {
    private val sent = mutableListOf<String>()

    private fun answering(body: String): ChapterRepositoryImpl {
        val engine = object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                sent += Buffer().also { request.body?.writeTo(it) }.readUtf8()
                return HttpResponse.Builder(200).addHeader("Content-Type", "application/json").body(body.encodeUtf8()).build()
            }

            override fun close() = Unit
        }
        val apollo = MutableStateFlow(ApolloClient.Builder().serverUrl("http://server.test/api/graphql").httpEngine(engine).build())
        return ChapterRepositoryImpl(apollo, unused(), unused())
    }

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            throw UnsupportedOperationException(method.name)
        } as T

    @Test
    fun markingReadReturnsTheTitlesWithTrackers() {
        val answer = """
            {"data":{"updateChapters":{"chapters":[
              {"__typename":"ChapterType","id":10,"mangaId":3,"manga":{"__typename":"MangaType","id":3,"trackRecords":{"totalCount":0}}},
              {"__typename":"ChapterType","id":11,"mangaId":5,"manga":{"__typename":"MangaType","id":5,"trackRecords":{"totalCount":2}}},
              {"__typename":"ChapterType","id":12,"mangaId":5,"manga":{"__typename":"MangaType","id":5,"trackRecords":{"totalCount":2}}}
            ]}}}
        """
        val tracked = runBlocking { answering(answer).updateChapters(listOf(10, 11, 12), read = true) }
        assertEquals(setOf(5L), tracked)
        assertTrue(sent.single().contains("\"withTracking\":true"), sent.single())
    }

    @Test
    fun otherChangesDoNotAskAboutTrackers() {
        val tracked = runBlocking {
            answering("""{"data":{"updateChapter":{"chapter":{"__typename":"ChapterType","id":10,"mangaId":3}}}}""").updateChapter(10, lastPageRead = 4)
        }
        assertEquals(emptySet(), tracked)
        assertTrue(sent.single().contains("\"withTracking\":false"), sent.single())
    }
}
