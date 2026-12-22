package dev.bunko.data.chapter

import dev.bunko.data.util.answered
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.core.prefs.Preference
import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.DeleteDownloadedChapterMutation
import dev.bunko.data.graphql.DeleteDownloadedChaptersMutation
import dev.bunko.data.graphql.FetchChapterPagesMutation
import dev.bunko.data.graphql.FetchChaptersMutation
import dev.bunko.data.graphql.GetLastReadChapterQuery
import dev.bunko.data.graphql.GetReadHistoryQuery
import dev.bunko.domain.chapter.model.ReadHistoryPage
import dev.bunko.data.graphql.GetMangaChaptersQuery
import dev.bunko.data.graphql.UpdateChapterMetaMutation
import dev.bunko.data.graphql.UpdateChapterMutation
import dev.bunko.data.graphql.UpdateChaptersMutation
import dev.bunko.data.graphql.fragment.ChapterFragment
import dev.bunko.data.graphql.fragment.ChapterWithMangaFragment
import dev.bunko.data.graphql.type.UpdateChapterPatchInput
import dev.bunko.data.manga.MangaRepositoryImpl.Companion.toManga
import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.base.MetaValues
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.server.Http
import dev.bunko.core.budget.MAX_PAGE_BYTES
import dev.bunko.domain.server.model.serverResource
import dev.bunko.domain.server.readBytesCapped
import dev.bunko.domain.updates.model.MangaAndChapter
import com.apollographql.apollo.api.Optional
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.prepareGet
import io.ktor.http.Url

class ChapterRepositoryImpl(
    private val apollo: ApolloAppClient,
    private val http: Http,
    private val serverUrl: Preference<Url>,
) : ChapterRepository {
    override suspend fun getChapters(mangaId: Long): List<Chapter> =
        apollo.fetch(GetMangaChaptersQuery(mangaId.toInt())).chapters.nodes.map { it.chapterFragment.toChapter() }

    override suspend fun getLastRead(): MangaAndChapter? =
        apollo.fetch(GetLastReadChapterQuery()).chapters.nodes.firstOrNull()
            ?.chapterWithMangaFragment?.toMangaAndChapter()
            ?.takeIf { (it.chapter.lastReadAt ?: 0L) > 0L }

    override suspend fun getReadHistory(
        since: Long,
        first: Int,
        offset: Int,
    ): ReadHistoryPage {
        val chapters = apollo.fetch(GetReadHistoryQuery(since, first, offset)).chapters
        return ReadHistoryPage(
            entries = chapters.nodes.map { it.chapterWithMangaFragment.toMangaAndChapter() },
            hasNextPage = chapters.pageInfo.hasNextPage,
        )
    }

    override suspend fun updateChapter(
        chapterId: Long,
        bookmarked: Boolean?,
        read: Boolean?,
        lastPageRead: Int?,
    ): Set<Long> {
        val chapter = apollo.mutate(UpdateChapterMutation(chapterId.toInt(), patch(bookmarked, read, lastPageRead), read == true))
            .updateChapter.answered("save the chapter").chapter
        return trackedTitles(listOf(chapter.mangaId to chapter.manga?.trackRecords?.totalCount))
    }

    override suspend fun updateChapters(
        chapterIds: List<Long>,
        bookmarked: Boolean?,
        read: Boolean?,
        lastPageRead: Int?,
    ): Set<Long> =
        trackedTitles(
            apollo.mutate(UpdateChaptersMutation(chapterIds.map { it.toInt() }, patch(bookmarked, read, lastPageRead), read == true))
                .updateChapters.answered("save the chapters").chapters.map { it.mangaId to it.manga?.trackRecords?.totalCount },
        )

    private fun trackedTitles(records: List<Pair<Int, Int?>>): Set<Long> =
        records.filter { (_, count) -> (count ?: 0) > 0 }.mapTo(HashSet()) { (mangaId, _) -> mangaId.toLong() }

    private fun patch(
        bookmarked: Boolean?,
        read: Boolean?,
        lastPageRead: Int?,
    ) = UpdateChapterPatchInput(
        isBookmarked = Optional.presentIfNotNull(bookmarked),
        isRead = Optional.presentIfNotNull(read),
        lastPageRead = Optional.presentIfNotNull(lastPageRead),
    )

    override suspend fun deleteDownloadedChapter(chapterId: Long) {
        apollo.mutate(DeleteDownloadedChapterMutation(chapterId.toInt()))
    }

    override suspend fun deleteDownloadedChapters(chapterIds: List<Long>) {
        apollo.mutate(DeleteDownloadedChaptersMutation(chapterIds.map { it.toInt() }))
    }

    override suspend fun updateChapterMeta(
        chapterId: Long,
        key: MetaKey,
        value: String,
    ) {
        apollo.mutate(UpdateChapterMetaMutation(chapterId.toInt(), key.key, value))
    }

    override suspend fun fetchChapters(mangaId: Long): List<Chapter> =
        apollo.mutate(FetchChaptersMutation(mangaId.toInt()))
            .fetchChapters.answered("fetch the chapters")
            .chapters.map { it.chapterFragment.toChapter() }

    override suspend fun getPages(chapterId: Long): List<String> =
        apollo.mutate(FetchChapterPagesMutation(chapterId.toInt())).fetchChapterPages.answered("list the pages").pages

    override suspend fun getPage(
        url: String,
        block: HttpRequestBuilder.() -> Unit,
    ): ByteArray {
        val realUrl = Url(serverResource(serverUrl.get().toString(), url))
        return http.value.prepareGet(realUrl, block).execute { it.readBytesCapped(MAX_PAGE_BYTES) }
    }

    companion object {
        internal fun ChapterFragment.toChapter(): Chapter =
            Chapter(
                id = id.toLong(),
                url = url,
                name = name,
                uploadDate = uploadDate,
                chapterNumber = chapterNumber.toFloat(),
                scanlator = scanlator,
                mangaId = mangaId.toLong(),
                read = isRead,
                bookmarked = isBookmarked,
                lastPageRead = lastPageRead,
                index = sourceOrder,
                fetchedAt = fetchedAt,
                realUrl = realUrl,
                pageCount = pageCount,
                lastReadAt = lastReadAt,
                downloaded = isDownloaded,
                meta = MetaValues.of(meta) { it.key to it.value }.let { values ->
                    Chapter.ChapterMeta(
                        bunkoPageOffset = values[MetaKey.PageOffset]?.toIntOrNull() ?: 0,
                        historyHiddenAt = values[MetaKey.HistoryHiddenAt]?.toLongOrNull() ?: 0,
                    )
                },
            )

        internal fun ChapterWithMangaFragment.toMangaAndChapter(): MangaAndChapter =
            MangaAndChapter(
                manga.mangaItemFragment.toManga(),
                chapterFragment.toChapter(),
            )
    }
}
