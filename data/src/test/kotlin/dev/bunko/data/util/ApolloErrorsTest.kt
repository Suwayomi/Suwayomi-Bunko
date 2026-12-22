/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.data.category.CategoryRepositoryImpl
import dev.bunko.domain.server.ConnectionError
import dev.bunko.domain.server.ServerAnswerException
import dev.bunko.domain.server.ServerException
import dev.bunko.domain.server.ServerRejectedException
import dev.bunko.domain.server.ServerUnauthorizedException
import dev.bunko.domain.server.isNetwork
import dev.bunko.domain.server.toConnectionError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8
import java.net.ConnectException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

class ApolloErrorsTest {
    private class FixedAnswer(private val answer: () -> String) : HttpEngine {
        override suspend fun execute(request: HttpRequest): HttpResponse =
            HttpResponse.Builder(200)
                .addHeader("Content-Type", "application/json")
                .body(answer().encodeUtf8())
                .build()

        override fun close() = Unit
    }

    private fun categories(engine: HttpEngine) =
        CategoryRepositoryImpl(MutableStateFlow(ApolloClient.Builder().serverUrl("http://server.test/api/graphql").httpEngine(engine).build()))

    private fun answering(body: String) = categories(FixedAnswer { body })

    private fun <T> failure(block: suspend () -> T): Throwable =
        runCatching { runBlocking { block() } }.exceptionOrNull() ?: error("the call did not fail")

    @Test
    fun graphQlErrorIsRejectedWithTheServersMessageOnly() {
        val body = """
            {"errors":[{"message":"Exception while fetching data (/createCategory) : Category name already exists\n\tat suwayomi.Foo(Foo.kt:1)"}],
             "data":{"createCategory":null}}
        """
        val error = failure { answering(body).createCategory("Reading") }
        assertIs<ServerRejectedException>(error)
        assertEquals("Category name already exists", error.message)
        assertIs<ConnectionError.Other>(error.toConnectionError())
    }

    @Test
    fun graphQlErrorOnAWatchedQueryIsRejectedToo() {
        val error = failure { answering("""{"errors":[{"message":"boom"}],"data":null}""").getCategories(false).first() }
        assertIs<ServerRejectedException>(error)
        assertEquals("boom", error.message)
    }

    @Test
    fun unauthorizedGraphQlErrorAsksForSignIn() {
        val error = failure { answering("""{"errors":[{"message":"Unauthorized"}],"data":null}""").getMangaCategories(1) }
        assertIs<ServerUnauthorizedException>(error)
        assertIs<ConnectionError.Unauthorized>(error.toConnectionError())
    }

    @Test
    fun nullPayloadWithoutErrorsIsAnAnswerError() {
        val error = failure { answering("""{"data":{"createCategory":null}}""").createCategory("Reading") }
        assertIs<ServerAnswerException>(error)
        assertEquals("The server did not create the category", error.message)
    }

    @Test
    fun answerWithoutDataIsAnAnswerError() {
        val error = failure { answering("""{"data":null}""").deleteCategory(3) }
        assertIs<ServerAnswerException>(error)
        assertEquals("The server sent no data", error.message)
    }

    @Test
    fun networkFailureStaysANetworkFailure() {
        val error = failure { categories(FixedAnswer { throw ConnectException("Connection refused") }).deleteCategory(3) }
        assertFalse(error is ServerException)
        val shown = error.toConnectionError()
        assertIs<ConnectionError.Unreachable>(shown)
        assert(shown.isNetwork)
    }

    @Test
    fun serverErrorKeepsAPlainMessage() {
        assertEquals("no such source", serverError("no such source"))
        assertEquals("Not found", serverError("Exception while fetching data (/manga) : Not found\r\n\r\njava.lang.Exception"))
        assertEquals("/manga", serverError("Exception while fetching data (/manga"))
    }
}
