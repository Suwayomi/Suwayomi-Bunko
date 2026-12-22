/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data

import android.content.Context
import dev.bunko.core.cadence.SERVER_PING
import dev.bunko.core.di.AppScope
import dev.bunko.core.di.ApplicationScope
import dev.bunko.data.backup.BackupRepositoryImpl
import dev.bunko.data.category.CategoryRepositoryImpl
import dev.bunko.data.chapter.ChapterRepositoryImpl
import dev.bunko.data.download.DownloadRepositoryImpl
import dev.bunko.data.extension.ExtensionRepositoryImpl
import dev.bunko.data.global.GlobalRepositoryImpl
import dev.bunko.data.library.LibraryRepositoryImpl
import dev.bunko.data.manga.MangaRepositoryImpl
import dev.bunko.data.offline.OfflineChapterFiles
import dev.bunko.data.schedule.AniListStatusFile
import dev.bunko.data.chapter.PendingProgressFile
import dev.bunko.data.manga.CoverAccentFile
import dev.bunko.domain.chapter.service.PendingProgressStore
import dev.bunko.domain.manga.service.CoverAccentStore
import dev.bunko.data.server.BaseOkHttp
import dev.bunko.data.server.baseOkHttp
import dev.bunko.data.server.externalHttp
import dev.bunko.data.server.serverHttp
import dev.bunko.data.settings.SettingsRepositoryImpl
import dev.bunko.data.sync.SyncRepositoryImpl
import dev.bunko.data.source.SourceRepositoryImpl
import dev.bunko.data.track.TrackRepositoryImpl
import dev.bunko.data.updates.UpdatesRepositoryImpl
import dev.bunko.data.user.UserRepositoryImpl
import dev.bunko.data.util.ApolloAuthInterceptor
import dev.bunko.data.util.ApolloReachabilityInterceptor
import dev.bunko.data.util.ApolloRetryInterceptor
import dev.bunko.data.util.apolloCacheFactory
import dev.bunko.data.util.cacheFileName
import dev.bunko.data.util.deleteApolloCache
import dev.bunko.data.util.KtorHttpEngine
import dev.bunko.data.util.KtorWebSocketEngine
import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.domain.server.ServerReachability
import dev.bunko.domain.server.credentialOrigins
import dev.bunko.domain.category.service.CategoryRepository
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.download.service.DownloadRepository
import dev.bunko.domain.extension.service.ExtensionRepository
import dev.bunko.domain.global.service.GlobalRepository
import dev.bunko.domain.library.service.LibraryRepository
import dev.bunko.domain.manga.service.MangaRepository
import dev.bunko.domain.offline.service.OfflineChapterStore
import dev.bunko.domain.schedule.AniListStatusStore
import dev.bunko.domain.server.AuthHeaders
import dev.bunko.domain.server.ExternalHttp
import dev.bunko.domain.server.Http
import dev.bunko.domain.server.HttpNoAuth
import dev.bunko.domain.server.ServerConnection
import dev.bunko.domain.server.followingClient
import dev.bunko.domain.server.model.Auth
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.settings.service.SettingsRepository
import dev.bunko.domain.sync.service.SyncRepository
import dev.bunko.domain.source.service.SourceRepository
import dev.bunko.domain.track.service.TrackRepository
import dev.bunko.domain.updates.service.UpdatesRepository
import dev.bunko.domain.user.service.UserRepository
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.annotations.ApolloExperimental
import com.apollographql.apollo.cache.normalized.FetchPolicy
import com.apollographql.apollo.cache.normalized.api.NormalizedCacheFactory
import com.apollographql.apollo.cache.normalized.doNotStore
import com.apollographql.apollo.cache.normalized.fetchPolicy
import com.apollographql.apollo.cache.normalized.normalizedCache
import com.apollographql.apollo.network.websocket.GraphQLWsProtocol
import com.apollographql.apollo.network.websocket.WebSocketNetworkTransport
import io.ktor.client.HttpClient
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Provides
import okio.FileSystem
import okio.Path.Companion.toOkioPath

typealias ApolloAppClient = StateFlow<ApolloClient>

typealias ApolloAppClientNoAuth = StateFlow<ApolloClient>

@OptIn(ApolloExperimental::class)
private fun getApolloClient(
    scope: ApplicationScope,
    httpClient: HttpClient,
    serverUrl: Url,
    authInterceptor: ApolloAuthInterceptor?,
    cache: NormalizedCacheFactory? = null,
    reachability: ServerReachability? = null,
): ApolloClient {
    val url = URLBuilder(serverUrl)
        .appendPathSegments("api", "graphql")
        .buildString()
    val socket = WebSocketNetworkTransport.Builder()
        .serverUrl(url)
        .pingInterval(SERVER_PING)
        .webSocketEngine(KtorWebSocketEngine(httpClient, scope))
        .wsProtocol(GraphQLWsProtocol(connectionPayload = { authInterceptor?.connectionPayload() }))
        .build()
    return ApolloClient.Builder()
        .serverUrl(url)
        .httpEngine(KtorHttpEngine(httpClient))
        .apply {
            if (cache != null) {
                normalizedCache(cache, writeToCacheAsynchronously = true)
                fetchPolicy(FetchPolicy.NetworkOnly)
                doNotStore(true)
            }
        }
        .apply {
            if (reachability != null) {
                addInterceptor(ApolloReachabilityInterceptor(reachability))
            }
        }
        .addInterceptor(ApolloRetryInterceptor)
        .apply {
            if (authInterceptor != null) {
                addInterceptor(authInterceptor.boundTo(socket))
            }
        }
        .subscriptionNetworkTransport(socket)
        .dispatcher(Dispatchers.IO)
        .build()
}

private data class Credentials(
    val auth: Auth,
    val username: String,
    val password: String,
)

private fun ServerPreferences.credentials() = Credentials(auth().get(), authUsername().get(), authPassword().get())

private data class ApolloKey(
    val http: HttpClient,
    val credentials: Credentials,
    val serverUrl: Url,
    val cacheName: String,
)

interface DataComponent {
    @get:AppScope
    @get:Provides
    val baseOkHttpFactory: BaseOkHttp
        get() = baseOkHttp()

    @AppScope
    @Provides
    fun httpFactory(
        scope: ApplicationScope,
        connection: ServerConnection,
        base: BaseOkHttp,
        authHeaders: AuthHeaders,
        json: Json,
    ): Http = serverHttp(scope, connection, base, authHeaders, json)

    @AppScope
    @Provides
    fun httpNoAuthFactory(
        scope: ApplicationScope,
        connection: ServerConnection,
        base: BaseOkHttp,
        json: Json,
    ): HttpNoAuth = serverHttp(scope, connection, base, null, json)

    @AppScope
    @Provides
    fun externalHttpFactory(
        scope: ApplicationScope,
        connection: ServerConnection,
        base: BaseOkHttp,
    ): ExternalHttp = externalHttp(scope, connection, base)

    @Provides
    @AppScope
    fun apolloAppClient(
        scope: ApplicationScope,
        http: HttpNoAuth,
        connection: ServerConnection,
        serverPreferences: ServerPreferences,
        apolloAuthInterceptor: ApolloAuthInterceptor,
        context: Context,
        serverReachability: ServerReachability,
    ): ApolloAppClient {
        fun key(client: HttpClient, credentials: Credentials) =
            ApolloKey(
                http = client,
                credentials = credentials,
                serverUrl = connection.value.serverUrl,
                cacheName = cacheFileName(
                    credentialOrigins(
                        serverPreferences.server().get(),
                        serverPreferences.port().get(),
                        serverPreferences.fallbackServer().get(),
                    ),
                    credentials.auth,
                    credentials.username,
                ),
            )
        val credentials = with(serverPreferences) { listOf(auth(), authUsername(), authPassword()) }
            .map { it.values() }.merge()
            .map { serverPreferences.credentials() }
        val keys = combine(http, credentials, ::key)
            .stateIn(scope, SharingStarted.Eagerly, key(http.value, serverPreferences.credentials()))
        var pruned = false
        return followingClient(
            scope,
            keys,
            build = { key ->
                val cache = apolloCacheFactory(context, key.cacheName, pruneOthers = !pruned)
                pruned = true
                getApolloClient(scope, key.http, key.serverUrl, apolloAuthInterceptor, cache, serverReachability)
            },
            close = ApolloClient::close,
            retired = { old -> if (old.cacheName != keys.value.cacheName) context.deleteApolloCache(old.cacheName) },
        )
    }

    @Provides
    @AppScope
    fun apolloAppClientNoAuth(
        scope: ApplicationScope,
        httpNoAuth: HttpNoAuth,
        connection: ServerConnection,
    ): ApolloAppClientNoAuth =
        followingClient(
            scope,
            httpNoAuth,
            build = { getApolloClient(scope, it, connection.value.serverUrl, null) },
            close = ApolloClient::close,
        )

    @Provides
    @AppScope
    fun settingsRepository(apolloAppClient: ApolloAppClient): SettingsRepository = SettingsRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun syncRepository(apolloAppClient: ApolloAppClient): SyncRepository = SyncRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun categoryRepository(apolloAppClient: ApolloAppClient): CategoryRepository = CategoryRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun chapterRepository(
        apolloAppClient: ApolloAppClient,
        http: Http,
        serverPreferences: ServerPreferences,
    ): ChapterRepository = ChapterRepositoryImpl(apolloAppClient, http, serverPreferences.serverUrl())

    @Provides
    @AppScope
    fun downloadRepository(apolloAppClient: ApolloAppClient): DownloadRepository = DownloadRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun extensionRepository(apolloAppClient: ApolloAppClient): ExtensionRepository = ExtensionRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun globalRepository(apolloAppClient: ApolloAppClient): GlobalRepository = GlobalRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun libraryRepository(apolloAppClient: ApolloAppClient): LibraryRepository = LibraryRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun mangaRepository(
        apolloAppClient: ApolloAppClient,
        http: Http,
        serverPreferences: ServerPreferences,
    ): MangaRepository = MangaRepositoryImpl(apolloAppClient, http, serverPreferences.serverUrl())

    @Provides
    @AppScope
    fun sourceRepository(apolloAppClient: ApolloAppClient): SourceRepository = SourceRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun updatesRepository(apolloAppClient: ApolloAppClient): UpdatesRepository = UpdatesRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun userRepository(
        apolloAppClientNoAuth: ApolloAppClientNoAuth,
        httpNoAuth: HttpNoAuth,
        serverPreferences: ServerPreferences,
    ): UserRepository = UserRepositoryImpl(apolloAppClientNoAuth, httpNoAuth, serverPreferences.serverUrl())

    @Provides
    @AppScope
    fun trackRepository(apolloAppClient: ApolloAppClient): TrackRepository = TrackRepositoryImpl(apolloAppClient)

    @Provides
    @AppScope
    fun backupRepository(
        apolloAppClient: ApolloAppClient,
        http: Http,
        serverPreferences: ServerPreferences,
    ): BackupRepository = BackupRepositoryImpl(apolloAppClient, http, serverPreferences.serverUrl())

    @Provides
    @AppScope
    fun offlineChapterStore(context: Context): OfflineChapterStore =
        OfflineChapterFiles(context.filesDir.toOkioPath() / "offline_chapters", FileSystem.SYSTEM)

    @Provides
    @AppScope
    fun aniListStatusStore(context: Context): AniListStatusStore =
        AniListStatusFile(context.filesDir.toOkioPath() / "anilist_statuses", FileSystem.SYSTEM)

    @Provides
    @AppScope
    fun pendingProgressStore(context: Context): PendingProgressStore =
        PendingProgressFile(context.filesDir.toOkioPath() / "pending_progress", FileSystem.SYSTEM)

    @Provides
    @AppScope
    fun coverAccentStore(context: Context): CoverAccentStore =
        CoverAccentFile(context.filesDir.toOkioPath() / "cover_accents", FileSystem.SYSTEM)
}
