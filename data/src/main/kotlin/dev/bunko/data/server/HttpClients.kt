/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.server

import com.diamondedge.logging.logging
import dev.bunko.core.cadence.Backoff
import dev.bunko.core.cadence.CONNECT_TIMEOUT
import dev.bunko.core.cadence.HTTP_RETRY
import dev.bunko.core.cadence.SERVER_PING
import dev.bunko.data.BuildConfig
import dev.bunko.domain.server.AuthHeaders
import dev.bunko.domain.server.CredentialOrigins
import dev.bunko.domain.server.ExternalHttp
import dev.bunko.domain.server.HttpConfig
import dev.bunko.domain.server.NetworkFailure
import dev.bunko.domain.server.ProxySettings
import dev.bunko.domain.server.ServerConnection
import dev.bunko.domain.server.credentialOrigins
import dev.bunko.domain.server.followingClient
import dev.bunko.domain.server.headerName
import dev.bunko.domain.server.model.Proxy
import dev.bunko.domain.server.parseFallbackOrigin
import dev.bunko.domain.server.trusts
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.ProxyBuilder
import io.ktor.client.engine.ProxyConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

typealias BaseOkHttp = OkHttpClient

private const val POOL_IDLE_CONNECTIONS = 5
private const val MAX_PORT = 65535
private val POOL_KEEP_ALIVE = 30.seconds
private val REQUEST_TIMEOUT = 60.seconds
internal val SOCKET_TIMEOUT = 45.seconds
private val EXTERNAL_REQUEST_TIMEOUT = 20.seconds
private val EXTERNAL_PING = 30.seconds

fun baseOkHttp(): BaseOkHttp =
    OkHttpClient.Builder()
        .connectionPool(ConnectionPool(POOL_IDLE_CONNECTIONS, POOL_KEEP_ALIVE.inWholeSeconds, TimeUnit.SECONDS))
        .build()

private fun ProxySettings.engineProxy(): ProxyConfig? =
    when (kind) {
        Proxy.NO_PROXY -> null
        Proxy.HTTP_PROXY -> ProxyBuilder.http(URLBuilder(host = httpHost, port = httpPort.coerceIn(0, MAX_PORT)).build())
        Proxy.SOCKS_PROXY -> ProxyBuilder.socks(socksHost, socksPort.coerceIn(0, MAX_PORT))
    }

private fun HttpMethod.isIdempotent() = this == HttpMethod.Get || this == HttpMethod.Head || this == HttpMethod.Options

internal class ServerAuthConfig {
    lateinit var headers: AuthHeaders
    var origins: CredentialOrigins = CredentialOrigins(null, null)
}

internal val ServerAuth = createClientPlugin("ServerAuth", ::ServerAuthConfig) {
    val headers = pluginConfig.headers
    val origins = pluginConfig.origins

    on(Send) { request ->
        val auth = headers.auth()
        val name = auth.headerName() ?: return@on proceed(request)
        if (!origins.trusts(request.url.build())) {
            request.headers.remove(name)
            return@on proceed(request)
        }
        val header = headers.current(auth)
        header?.let { request.headers[it.name] = it.value }
        val call = proceed(request)
        if (!NetworkFailure.isAuthStatus(call.response.status.value)) return@on call
        val renewed = headers.renewed(auth, header) ?: return@on call
        request.headers[renewed.name] = renewed.value
        proceed(request)
    }
}

internal fun HttpClientConfig<*>.serverTimeouts(
    request: Duration = REQUEST_TIMEOUT,
    socket: Duration = SOCKET_TIMEOUT,
) {
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT.inWholeMilliseconds
        requestTimeoutMillis = request.inWholeMilliseconds
        socketTimeoutMillis = socket.inWholeMilliseconds
    }
}

internal fun HttpClientConfig<*>.retryIdempotent(policy: Backoff = HTTP_RETRY) {
    install(HttpRequestRetry) {
        maxRetries = policy.attempts
        retryOnExceptionIf { request, cause ->
            request.method.isIdempotent() && NetworkFailure.of(cause)?.isRepeatable(request.isLongCall) == true
        }
        retryIf { request, response ->
            request.method.isIdempotent() && NetworkFailure.isRetryableStatus(response.status.value)
        }
        delayMillis { retry -> policy.jittered(retry - 1).inWholeMilliseconds }
    }
}

private fun serverClient(
    settings: HttpConfig,
    base: BaseOkHttp,
    authHeaders: AuthHeaders?,
    json: Json,
): HttpClient =
    HttpClient(OkHttp) {
        expectSuccess = true

        defaultRequest {
            url(settings.serverUrl.toString())
        }

        engine {
            preconfigured = base
            proxy = settings.proxy.engineProxy()
            config {
                addInterceptor(HiddenUnauthorized)
                addInterceptor(BasicUploadCsrf)
                val primary = settings.serverUrl.toString().toHttpUrlOrNull()?.origin()
                val fallback = parseFallbackOrigin(settings.fallbackServer, settings.serverUrl.protocol.name, settings.serverUrl.port)
                    ?.toHttpUrl()
                if (primary != null && fallback != null && !fallback.sameOrigin(primary)) {
                    addInterceptor(ServerFailover(primary, fallback))
                }
            }
        }
        if (authHeaders != null) {
            install(ServerAuth) {
                headers = authHeaders
                origins = credentialOrigins(settings.serverUrl, settings.fallbackServer)
            }
        }
        serverTimeouts()
        retryIdempotent()
        install(ContentNegotiation) {
            json(json)
        }
        install(WebSockets) {
            pingIntervalMillis = SERVER_PING.inWholeMilliseconds
        }
        if (BuildConfig.DEBUG) {
            install(Logging) {
                level = LogLevel.HEADERS
                logger = object : Logger {
                    val log = logging("HttpClient")

                    override fun log(message: String) {
                        log.info { message }
                    }
                }
            }
        }
    }

private fun externalClient(
    proxy: ProxySettings,
    base: BaseOkHttp,
): HttpClient =
    HttpClient(OkHttp) {
        engine {
            preconfigured = base
            this.proxy = proxy.engineProxy()
        }
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT.inWholeMilliseconds
            requestTimeoutMillis = EXTERNAL_REQUEST_TIMEOUT.inWholeMilliseconds
        }
        install(WebSockets) {
            pingIntervalMillis = EXTERNAL_PING.inWholeMilliseconds
        }
    }

fun serverHttp(
    scope: CoroutineScope,
    connection: ServerConnection,
    base: BaseOkHttp,
    authHeaders: AuthHeaders?,
    json: Json,
): StateFlow<HttpClient> = followingClient(scope, connection, build = { serverClient(it, base, authHeaders, json) }, close = HttpClient::close)

fun externalHttp(
    scope: CoroutineScope,
    connection: ServerConnection,
    base: BaseOkHttp,
): ExternalHttp {
    val proxy = connection.map { it.proxy }.stateIn(scope, SharingStarted.Eagerly, connection.value.proxy)
    return followingClient(scope, proxy, build = { externalClient(it, base) }, close = HttpClient::close)
}
