package dev.bunko.data.util

import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Query
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.interceptor.ApolloInterceptor
import com.apollographql.apollo.interceptor.ApolloInterceptorChain
import dev.bunko.core.cadence.GRAPHQL_RETRY
import dev.bunko.data.graphql.FetchChapterPagesMutation
import dev.bunko.data.graphql.FetchChaptersMutation
import dev.bunko.data.server.LongCall
import dev.bunko.data.server.isRepeatable
import dev.bunko.domain.server.NetworkFailure
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

object ApolloRetryInterceptor : ApolloInterceptor {
    override fun <D : Operation.Data> intercept(
        request: ApolloRequest<D>,
        chain: ApolloInterceptorChain,
    ): Flow<ApolloResponse<D>> {
        if (!request.operation.isReplayable()) return chain.proceed(request)
        val longCall = request.executionContext[LongCall] != null
        return flow {
            var failures = 0
            while (true) {
                val response = chain.proceed(request).first()
                val wait = if (response.isTransientFailure(longCall)) GRAPHQL_RETRY.retry(failures++) else null
                if (wait == null) {
                    emit(response)
                    return@flow
                }
                delay(wait)
            }
        }
    }

    private fun Operation<*>.isReplayable() =
        this is Query<*> || this is FetchChaptersMutation || this is FetchChapterPagesMutation

    private fun ApolloResponse<*>.isTransientFailure(longCall: Boolean): Boolean =
        when (val e = exception) {
            is ApolloNetworkException -> (NetworkFailure.of(e) ?: NetworkFailure.Dropped).isRepeatable(longCall)
            is ApolloHttpException -> NetworkFailure.isRetryableStatus(e.statusCode)
            else -> false
        }
}
