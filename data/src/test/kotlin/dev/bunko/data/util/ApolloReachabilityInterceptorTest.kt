/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.NetworkTransport
import dev.bunko.data.graphql.DownloadStatusChangedSubscription
import dev.bunko.domain.server.ServerReachability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.net.ConnectException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApolloReachabilityInterceptorTest {
    private class Socket(
        private val refused: Boolean,
    ) : NetworkTransport {
        override fun <D : Operation.Data> execute(request: ApolloRequest<D>): Flow<ApolloResponse<D>> {
            val response = ApolloResponse.Builder(request.operation, request.requestUuid)
            if (refused) response.exception(ApolloNetworkException("refused", ConnectException("refused")))
            return flowOf(response.build())
        }

        override fun dispose() = Unit
    }

    private fun subscribe(
        reachability: ServerReachability,
        refused: Boolean,
    ) = runBlocking {
        ApolloClient.Builder()
            .serverUrl("http://localhost/api/graphql")
            .addInterceptor(ApolloReachabilityInterceptor(reachability))
            .subscriptionNetworkTransport(Socket(refused))
            .build()
            .use { it.subscription(DownloadStatusChangedSubscription()).toFlow().toList() }
    }

    @Test
    fun `a subscription's update reports the server back, and its refused socket reports it gone`() {
        val reachability = ServerReachability()
        reachability.reportUnreachable()
        subscribe(reachability, refused = false)
        assertFalse(reachability.offline.value)
        subscribe(reachability, refused = true)
        assertTrue(reachability.offline.value)
    }
}
