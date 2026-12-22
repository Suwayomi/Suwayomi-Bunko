/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain

import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaStatus
import java.lang.reflect.Proxy

inline fun <reified T : Any> unused(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        throw UnsupportedOperationException("${T::class.simpleName}.${method.name} is not part of this test")
    } as T

fun testManga(
    id: Long,
    title: String = "Title $id",
    sourceId: Long = 1,
    inLibrary: Boolean = false,
) = Manga(
    id = id,
    sourceId = sourceId,
    url = "/manga/$id",
    title = title,
    thumbnailUrl = null,
    initialized = true,
    inLibrary = inLibrary,
    status = MangaStatus.ONGOING,
    chaptersLastFetchedAt = null,
)

fun testChapter(
    id: Long,
    mangaId: Long,
    number: Float,
    uploadDate: Long = 0,
) = Chapter(
    id = id,
    url = "/chapter/$id",
    name = "Chapter $number",
    uploadDate = uploadDate,
    chapterNumber = number,
    scanlator = null,
    mangaId = mangaId,
    read = false,
    bookmarked = false,
    lastPageRead = 0,
    index = id.toInt(),
    fetchedAt = 0,
    realUrl = null,
    pageCount = null,
    lastReadAt = null,
    downloaded = false,
    meta = Chapter.ChapterMeta(),
)
