package dev.bunko.domain.chapter.service

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ReadHistoryPage
import dev.bunko.domain.updates.model.MangaAndChapter
import io.ktor.client.request.HttpRequestBuilder

interface ChapterRepository {
    suspend fun getChapters(mangaId: Long): List<Chapter>

    suspend fun getLastRead(): MangaAndChapter?

    suspend fun getReadHistory(
        since: Long,
        first: Int,
        offset: Int,
    ): ReadHistoryPage

    suspend fun updateChapter(
        chapterId: Long,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
    ): Set<Long>

    suspend fun updateChapters(
        chapterIds: List<Long>,
        bookmarked: Boolean? = null,
        read: Boolean? = null,
        lastPageRead: Int? = null,
    ): Set<Long>

    suspend fun deleteDownloadedChapter(chapterId: Long)

    suspend fun deleteDownloadedChapters(chapterIds: List<Long>)

    suspend fun updateChapterMeta(
        chapterId: Long,
        key: MetaKey,
        value: String,
    )

    suspend fun fetchChapters(mangaId: Long): List<Chapter>

    suspend fun getPages(chapterId: Long): List<String>

    suspend fun getPage(
        url: String,
        block: HttpRequestBuilder.() -> Unit,
    ): ByteArray
}
