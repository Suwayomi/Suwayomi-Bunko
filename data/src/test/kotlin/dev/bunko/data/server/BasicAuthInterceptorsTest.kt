/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class BasicAuthInterceptorsTest {
    private val upload = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("operations", "{}").build()
    private val sent = mutableListOf<Request>()
    private val limits = mutableListOf<Int>()

    private fun send(
        request: Request,
        code: Int = 200,
        vararg headers: Pair<String, String>,
    ): Response {
        val network = Interceptor { chain ->
            sent += chain.request()
            limits += chain.readTimeoutMillis()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
                .body("".toResponseBody())
                .build()
        }
        return OkHttpClient.Builder()
            .addInterceptor(HiddenUnauthorized)
            .addInterceptor(BasicUploadCsrf)
            .addInterceptor(network)
            .readTimeout(5, TimeUnit.MINUTES)
            .build()
            .newCall(request)
            .execute()
    }

    private fun request() = Request.Builder().url("http://server.test/api/graphql")

    @Test
    fun aNotFoundThatAsksForALoginIsUnauthorized() {
        assertEquals(401, send(request().build(), 404, "WWW-Authenticate" to "Basic").code)
        assertEquals(404, send(request().build(), 404).code)
    }

    @Test
    fun aBasicUploadCarriesTheCookiesOfTheSessionItOpened() {
        send(
            request().header("Authorization", "Basic dTpw").post(upload).build(),
            200,
            "Set-Cookie" to "JSESSIONID=node1; Path=/; HttpOnly",
            "Set-Cookie" to "suwayomi-basic-csrf=token; Path=/; HttpOnly",
        )

        assertEquals(listOf(null, "JSESSIONID=node1; suwayomi-basic-csrf=token"), sent.map { it.header("Cookie") })
        assertEquals("json", sent.first().body?.contentType()?.subtype)
        assertEquals("multipart", sent.last().body?.contentType()?.type)
    }

    @Test
    fun onlyTheUploadWaitsLongForItsAnswer() {
        send(request().header("Authorization", "Basic dTpw").post(upload).build())

        assertEquals(listOf(45_000, 300_000), limits)
    }

    @Test
    fun anOlderServerGetsTheUploadWithoutCookies() {
        send(request().header("Authorization", "Basic dTpw").post(upload).build())

        assertEquals(listOf(null, null), sent.map { it.header("Cookie") })
    }

    @Test
    fun onlyABasicUploadOpensASession() {
        send(request().header("Authorization", "Bearer token").post(upload).build())
        send(request().header("Authorization", "Basic dTpw").post("{}".toRequestBody()).build())

        assertEquals(2, sent.size)
    }
}
