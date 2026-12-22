/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.HttpURLConnection.HTTP_NOT_FOUND
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED
import java.util.concurrent.TimeUnit

internal object HiddenUnauthorized : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code != HTTP_NOT_FOUND || response.header("WWW-Authenticate") == null) return response
        return response.newBuilder().code(HTTP_UNAUTHORIZED).message("Unauthorized").build()
    }
}

internal object BasicUploadCsrf : Interceptor {
    private const val CSRF_COOKIE = "suwayomi-basic-csrf="
    private const val PROBE = """{"query":"{ aboutServer { name } }"}"""
    private val JSON = "application/json".toMediaType()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isBasicUpload()) return chain.proceed(request)
        val cookies = chain.withReadTimeout(SOCKET_TIMEOUT.inWholeMilliseconds.toInt(), TimeUnit.MILLISECONDS)
            .proceed(request.newBuilder().post(PROBE.toRequestBody(JSON)).build())
            .use { response -> response.headers("Set-Cookie").map { it.substringBefore(';').trim() } }
        if (cookies.none { it.startsWith(CSRF_COOKIE) }) return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Cookie", cookies.joinToString("; ")).build())
    }

    private fun Request.isBasicUpload() =
        header("Authorization")?.startsWith("Basic ") == true && body?.contentType()?.type == "multipart"
}
