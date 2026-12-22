/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import dev.bunko.domain.server.ExternalHttp
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType

internal object AniList {
    const val API = "https://graphql.anilist.co"

    suspend fun post(
        http: ExternalHttp,
        body: String,
    ): HttpResponse =
        http.value.post(API) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
}
