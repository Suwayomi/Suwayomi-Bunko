package dev.bunko.data.util

import dev.bunko.domain.server.AuthHeader
import dev.bunko.domain.server.AuthHeaders
import dev.bunko.domain.server.NetworkFailure
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Subscription
import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloWebSocketClosedException
import com.apollographql.apollo.exception.DefaultApolloException
import com.apollographql.apollo.exception.SubscriptionOperationException
import com.apollographql.apollo.interceptor.ApolloInterceptor
import com.apollographql.apollo.interceptor.ApolloInterceptorChain
import com.apollographql.apollo.network.websocket.WebSocketNetworkTransport
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import me.tatarka.inject.annotations.Inject

@Inject
class ApolloAuthInterceptor(
    private val authHeaders: AuthHeaders,
) : ApolloInterceptor {
    override fun <D : Operation.Data> intercept(
        request: ApolloRequest<D>,
        chain: ApolloInterceptorChain,
    ): Flow<ApolloResponse<D>> = intercept(request, chain, socket = null)

    fun boundTo(socket: WebSocketNetworkTransport): ApolloInterceptor =
        object : ApolloInterceptor {
            override fun <D : Operation.Data> intercept(
                request: ApolloRequest<D>,
                chain: ApolloInterceptorChain,
            ): Flow<ApolloResponse<D>> = intercept(request, chain, socket)
        }

    private fun <D : Operation.Data> intercept(
        request: ApolloRequest<D>,
        chain: ApolloInterceptorChain,
        socket: WebSocketNetworkTransport?,
    ): Flow<ApolloResponse<D>> {
        val auth = authHeaders.auth()
        val header = authHeaders.current(auth)
        return flow {
            var renewed = false
            chain.proceed(request.with(header)).collect { response ->
                if (renewed || !response.isAuthFailure()) return@collect emit(response)
                val next = authHeaders.renewed(auth, header) ?: return@collect emit(response)
                log.warn { "${request.operation.name()} - Auth rejected, retrying with a renewed credential" }
                renewed = true
                if (request.operation is Subscription<*>) socket?.closeConnection(DefaultApolloException(SOCKET_RENEWED))
                emitAll(chain.proceed(request.with(next)))
            }
        }
    }

    fun connectionPayload(): Map<String, String>? = authHeaders.connectionPayload()

    private fun <D : Operation.Data> ApolloRequest<D>.with(header: AuthHeader?): ApolloRequest<D> {
        header ?: return this
        return newBuilder()
            .httpHeaders(
                httpHeaders.orEmpty().filterNot { it.name.equals(header.name, ignoreCase = true) } +
                    HttpHeader(header.name, header.value),
            )
            .build()
    }

    private fun ApolloResponse<*>.isAuthFailure(): Boolean {
        val e = exception
        return when {
            e is ApolloHttpException && NetworkFailure.isAuthStatus(e.statusCode) -> true
            e is ApolloWebSocketClosedException && e.code in NetworkFailure.AUTH_WS_CLOSE_CODES -> true
            e is SubscriptionOperationException && NetworkFailure.looksUnauthorized(e.payload?.toString()) -> true
            NetworkFailure.looksUnauthorized(e?.message) -> true
            else -> errors?.any { NetworkFailure.looksUnauthorized(it.message) } == true
        }
    }

    companion object {
        private const val SOCKET_RENEWED = "The websocket's credential was renewed"
        private val log = logging()
    }
}
