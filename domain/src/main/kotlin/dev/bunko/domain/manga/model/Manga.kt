/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.model

import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.source.model.Source

data class Manga(
    val id: Long,
    val sourceId: Long,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val thumbnailUrlLastFetched: Long = 0,
    val initialized: Boolean,
    val inLibrary: Boolean,
    val status: MangaStatus,
    val chaptersLastFetchedAt: Long?,
    val source: Source? = null,
    val artist: String? = null,
    val author: String? = null,
    val description: String? = null,
    val genre: List<String> = emptyList(),
    val realUrl: String? = null,
    val meta: MangaMeta = MangaMeta(),
    val inLibraryAt: Long = 0,
    val unreadCount: Int? = null,
    val downloadCount: Int? = null,
    val chapterCount: Int? = null,
    val bookmarkCount: Int? = null,
    val latestUploadAt: Long? = null,
    val latestFetchAt: Long? = null,
    val lastReadAt: Long? = null,
)

data class MangaMeta(
    val bunkoReaderMode: String = DEFAULT_READER_MODE,
    val chapterOptions: ChapterListOptions? = null,
    val orientation: String? = null,
) {
    companion object {
        const val DEFAULT_READER_MODE = "default"
    }
}

enum class MangaStatus {
    UNKNOWN,
    ONGOING,
    COMPLETED,
    LICENSED,
    PUBLISHING_FINISHED,
    CANCELLED,
    ON_HIATUS,
}
