/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import dev.bunko.core.prefs.Preference
import dev.bunko.data.backup.BackupRepositoryImpl
import dev.bunko.data.extension.ExtensionRepositoryImpl
import dev.bunko.data.util.ApolloRetryInterceptor
import dev.bunko.data.util.KtorHttpEngine
import dev.bunko.domain.server.NetworkFailure
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.SocketTimeoutException
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okio.Buffer
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class ServerTimeoutsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val backup = byteArrayOf(1, 2, 3, 4, 5)
    private val sent = mutableListOf<HttpMethod>()

    private class App(
        client: HttpClient,
        url: String,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        engine: HttpEngine = KtorHttpEngine(client),
    ) {
        private val apollo = MutableStateFlow(
            ApolloClient.Builder()
                .serverUrl("$url/api/graphql")
                .httpEngine(engine)
                .addInterceptor(ApolloRetryInterceptor)
                .dispatcher(dispatcher)
                .build(),
        )
        val backups = BackupRepositoryImpl(apollo, MutableStateFlow(client), FixedUrl(url))
        val extensions = ExtensionRepositoryImpl(apollo)
    }

    private fun upload() = folder.newFile().apply { writeBytes(backup) }.toOkioPath()

    private suspend fun App.createBackup() =
        backups.createBackup(includeCategories = true, includeChapters = true, folder.root.toOkioPath()) {}

    private fun TestScope.app(answer: MockRequestHandler): App {
        val clock = StandardTestDispatcher(testScheduler)
        val client = HttpClient(MockEngine) {
            serverTimeouts()
            retryIdempotent()
            engine {
                dispatcher = clock
                addHandler { request ->
                    sent += request.method
                    answer(request)
                }
            }
        }
        return App(client, "http://server.test", clock)
    }

    private suspend fun HttpRequestData.quiet(time: Duration = Duration.INFINITE) {
        val limit = getCapabilityOrNull(HttpTimeoutCapability)!!.socketTimeoutMillis!!.milliseconds
        delay(minOf(time, limit))
        if (time > limit) throw SocketTimeoutException(this)
    }

    private suspend fun HttpRequestData.moving(time: Duration) = repeat((time / 30.seconds).toInt()) { quiet(30.seconds) }

    private suspend fun TestScope.assertGivesUpAfter(
        time: Duration,
        call: suspend () -> Unit,
    ) {
        val started = currentTime
        val error = assertFails { call() }
        assertEquals(NetworkFailure.SlowAnswer, NetworkFailure.of(error), error.stackTraceToString())
        assertEquals(time, (currentTime - started).milliseconds)
    }

    private fun assertWaitsFiveMinutes(call: suspend App.() -> Unit) =
        runTest {
            app { request ->
                if (request.method == HttpMethod.Post) {
                    request.moving(10.minutes)
                    request.quiet(5.minutes - 1.seconds)
                }
                respond(ANSWER)
            }.call()
            sent.clear()

            assertGivesUpAfter(5.minutes) {
                app { request ->
                    request.quiet()
                    respond(ANSWER)
                }.call()
            }
            assertEquals(1, sent.size)
        }

    @Test
    fun `validating a backup waits five minutes and sends it once`() = assertWaitsFiveMinutes { backups.validateBackup(upload()) }

    @Test
    fun `restoring a backup waits five minutes and sends it once`() = assertWaitsFiveMinutes { backups.restoreBackup(upload()) }

    @Test
    fun `installing an extension file waits five minutes and sends it once`() =
        assertWaitsFiveMinutes { extensions.installExtension(Buffer().write(backup), "extension.apk") }

    @Test
    fun `building a backup waits five minutes and asks once`() = assertWaitsFiveMinutes { createBackup() }

    @Test
    fun `a silent backup download ends after 45 seconds and is asked for once`() =
        runTest {
            val app = app { request ->
                if (request.method == HttpMethod.Get) request.quiet()
                respond(ANSWER)
            }

            assertGivesUpAfter(45.seconds) { app.createBackup() }

            assertEquals(listOf(HttpMethod.Post, HttpMethod.Get), sent)
        }

    @Test
    fun `a dropped connection is tried again`() =
        runTest {
            assertFails { app { throw IOException("reset") }.backups.validateBackup(upload()) }
            assertEquals(List(3) { HttpMethod.Post }, sent)
            sent.clear()

            assertFails { app { request -> if (request.method == HttpMethod.Get) throw IOException("reset") else respond(ANSWER) }.createBackup() }
            assertEquals(listOf(HttpMethod.Post) + List(3) { HttpMethod.Get }, sent)
        }

    @Test
    fun `any other request keeps its limits`() =
        runTest {
            val silent = app { request ->
                request.quiet()
                respond(ANSWER)
            }
            assertGivesUpAfter(45.seconds) { silent.extensions.uninstallExtension("extension") }
            val slow = app { request ->
                request.moving(10.minutes)
                respond(ANSWER)
            }
            assertGivesUpAfter(60.seconds) { slow.extensions.uninstallExtension("extension") }
            sent.clear()

            assertFails { silent.backups.restoreStatus("1") }
            assertEquals(3, sent.size)
        }

    private fun overSockets(
        answer: OutputStream.() -> Unit,
        engine: (HttpClient) -> HttpEngine = { AnsweringEngine },
        call: suspend App.() -> Unit,
    ) = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        thread(isDaemon = true) {
            server.accept().use { connection ->
                connection.getOutputStream().answer()
                connection.getInputStream().readBytes()
            }
        }
        HttpClient(OkHttp) { serverTimeouts(request = 200.milliseconds, socket = 1.seconds) }.use { client ->
            val app = App(client, "http://127.0.0.1:${server.localPort}", engine = engine(client))
            runBlocking { withTimeout(30.seconds) { app.call() } }
        }
    }

    private fun OutputStream.send(
        length: Int,
        body: String = "",
    ) = write("HTTP/1.1 200 OK\r\nContent-Length: $length\r\nConnection: close\r\n\r\n$body".toByteArray())

    @Test
    fun `an answer may come after the client's own limits`() =
        overSockets(
            answer = {
                Thread.sleep(1_500)
                send(ANSWER.length, ANSWER)
            },
            engine = ::KtorHttpEngine,
        ) {
            assertEquals("1", backups.restoreBackup(upload()).first)
        }

    @Test
    fun `a download may take longer than both limits while bytes arrive`() =
        overSockets(
            answer = {
                send(backup.size)
                backup.forEach {
                    Thread.sleep(300)
                    write(it.toInt())
                }
            },
        ) {
            var received = 0L

            val file = backups.createBackup(includeCategories = true, includeChapters = true, folder.root.toOkioPath()) {
                onDownload { bytes, _ -> received = bytes }
            }

            assertContentEquals(backup, file.toFile().readBytes())
            assertEquals(backup.size.toLong(), received)
        }

    @Test
    fun `a download that stops halfway ends with the socket limit`() =
        overSockets(answer = { send(10, "half") }) {
            val error = assertFails { createBackup() }

            assertEquals(NetworkFailure.SlowAnswer, NetworkFailure.of(error), error.stackTraceToString())
            assertEquals(emptyList(), folder.root.list().orEmpty().toList())
        }

    private object AnsweringEngine : HttpEngine {
        override suspend fun execute(request: HttpRequest) = HttpResponse.Builder(200).body(Buffer().writeUtf8(ANSWER)).build()

        override fun close() = Unit
    }

    private class FixedUrl(
        private val url: String,
    ) : Preference<Url> by unused() {
        override fun get() = Url(url)
    }

    private companion object {
        const val ANSWER = """
            {"data": {
              "createBackup": {"url": "/api/graphql/files/backup/bunko.tachibk"},
              "validateBackup": {"missingSources": []},
              "restoreBackup": {"id": "1", "status": null},
              "restoreStatus": null,
              "installExternalExtension": {"clientMutationId": null}
            }}
        """

        inline fun <reified T : Any> unused(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
                throw UnsupportedOperationException(method.name)
            } as T
    }
}
