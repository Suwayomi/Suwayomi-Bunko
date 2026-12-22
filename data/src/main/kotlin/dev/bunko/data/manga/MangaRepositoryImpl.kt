package dev.bunko.data.manga

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.util.answered
import dev.bunko.data.util.dataOrRejected
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed
import dev.bunko.data.graphql.GetMangaQuery
import dev.bunko.data.graphql.RefreshMangaMutation
import dev.bunko.data.graphql.DeleteMangaMetaMutation
import dev.bunko.data.graphql.SetMangaMetaMutation
import dev.bunko.data.graphql.fragment.LibraryMangaFragment
import dev.bunko.data.graphql.fragment.MangaItemFragment
import dev.bunko.data.graphql.fragment.MangaFragment
import dev.bunko.data.source.SourceRepositoryImpl.Companion.toSource
import dev.bunko.data.util.toFlowWithCache
import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.base.MetaValues
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.manga.model.Manga
import dev.bunko.domain.manga.model.MangaMeta
import dev.bunko.domain.manga.model.MangaStatus
import dev.bunko.domain.manga.service.MangaRepository
import dev.bunko.domain.source.model.Source
import com.diamondedge.logging.logging
import dev.bunko.core.budget.MAX_PAGE_BYTES
import dev.bunko.core.prefs.Preference
import dev.bunko.domain.server.Http
import dev.bunko.domain.server.model.serverResource
import dev.bunko.domain.server.readBytesCapped
import io.ktor.client.request.prepareGet
import io.ktor.http.Url
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import dev.bunko.data.graphql.type.MangaStatus as GqlMangaStatus

class MangaRepositoryImpl(
    private val apollo: ApolloAppClient,
    private val http: Http,
    private val serverUrl: Preference<Url>,
) : MangaRepository {
    override suspend fun getCover(path: String): ByteArray =
        http.value.prepareGet(serverResource(serverUrl.get().toString(), path)).execute { it.readBytesCapped(MAX_PAGE_BYTES) }

    override fun getManga(
        mangaId: Long,
        cacheFirst: Boolean,
    ): Flow<Manga> =
        apollo.value.query(GetMangaQuery(mangaId.toInt()))
            .toFlowWithCache(cacheFirst)
            .map {
                val manga = it.dataOrRejected.manga
                manga.mangaFragment.toManga(manga.source?.sourceFragment?.toSource())
            }

    override suspend fun refreshManga(mangaId: Long): Manga {
        val manga = apollo.mutate(RefreshMangaMutation(mangaId.toInt())).fetchManga.answered("refresh the title").manga
        return manga.mangaFragment.toManga(manga.source?.sourceFragment?.toSource())
    }

    override suspend fun updateMangaMeta(
        mangaId: Long,
        key: MetaKey,
        value: String,
    ) {
        apollo.mutate(SetMangaMetaMutation(mangaId.toInt(), key.key, value)).setMangaMeta.answered("save the title's options")
    }

    override suspend fun deleteMangaMeta(
        mangaId: Long,
        key: MetaKey,
    ) {
        apollo.mutate(DeleteMangaMetaMutation(mangaId.toInt(), key.key)).deleteMangaMeta.answered("reset the title's options")
    }

    companion object {
        private val log = logging()

        private val metaJson = Json { ignoreUnknownKeys = true }

        private fun MangaFragment.toMangaMeta(): MangaMeta {
            val values = MetaValues.of(meta) { it.key to it.value }
            return MangaMeta(
                bunkoReaderMode = values[MetaKey.ReaderMode].orEmpty(),
                chapterOptions = values[MetaKey.ChapterOptions]?.let(::decodeChapterOptions),
                orientation = values[MetaKey.Orientation],
            )
        }

        // a value written by a newer or broken client falls back to the default instead of failing the whole manga
        private fun decodeChapterOptions(value: String): ChapterListOptions? =
            runCatching { metaJson.decodeFromString(ChapterListOptions.serializer(), value) }
                .onFailure { log.warn(it) { "Ignoring unreadable chapter options" } }
                .getOrNull()

        private fun GqlMangaStatus.toMangaStatus(): MangaStatus = sameNamed<MangaStatus>() ?: MangaStatus.UNKNOWN

        internal fun MangaItemFragment.toManga(
            source: Source? = null,
            latestUploadAt: Long? = null,
        ): Manga = manga(this, details = null, library = null, source, latestUploadAt)

        internal fun MangaFragment.toManga(
            source: Source? = null,
            latestUploadAt: Long? = null,
        ): Manga = manga(mangaItemFragment, details = this, library = null, source, latestUploadAt)

        internal fun LibraryMangaFragment.toManga(): Manga =
            manga(
                mangaFragment.mangaItemFragment,
                details = mangaFragment,
                library = this,
                source = source?.sourceFragment?.toSource(),
                latestUploadAt = latestUploadedChapter?.uploadDate,
            )

        private fun manga(
            item: MangaItemFragment,
            details: MangaFragment?,
            library: LibraryMangaFragment?,
            source: Source?,
            latestUploadAt: Long?,
        ): Manga =
            Manga(
                id = item.id.toLong(),
                sourceId = item.sourceId,
                url = item.url,
                title = item.title,
                thumbnailUrl = item.thumbnailUrl,
                thumbnailUrlLastFetched = item.thumbnailUrlLastFetched ?: 0,
                initialized = item.initialized,
                inLibrary = item.inLibrary,
                status = item.status.toMangaStatus(),
                chaptersLastFetchedAt = item.chaptersLastFetchedAt,
                source = source,
                artist = details?.artist,
                author = details?.author,
                description = details?.description,
                genre = details?.genre.orEmpty(),
                realUrl = details?.realUrl,
                meta = details?.toMangaMeta() ?: MangaMeta(),
                inLibraryAt = library?.inLibraryAt ?: 0,
                unreadCount = library?.unreadCount,
                downloadCount = library?.downloadCount,
                chapterCount = library?.chapters?.totalCount,
                bookmarkCount = library?.bookmarkCount,
                latestUploadAt = latestUploadAt,
                latestFetchAt = library?.latestFetchedChapter?.fetchedAt,
                lastReadAt = library?.let { maxOf(it.latestReadChapter?.lastReadAt ?: 0, it.lastReadChapter?.lastReadAt ?: 0) }?.takeIf { it > 0 },
            )
    }
}
