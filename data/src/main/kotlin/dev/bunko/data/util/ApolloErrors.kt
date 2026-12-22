/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.util

import dev.bunko.data.ApolloAppClient
import dev.bunko.domain.server.NetworkFailure
import dev.bunko.domain.server.ServerAnswerException
import dev.bunko.domain.server.ServerRejectedException
import dev.bunko.domain.server.ServerUnauthorizedException
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.ExecutionContext
import com.apollographql.apollo.api.Mutation
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.Query

internal val <D : Operation.Data> ApolloResponse<D>.dataOrRejected: D
    get() {
        exception?.let { throw it }
        val errors = errors.orEmpty()
        if (errors.isNotEmpty()) {
            val message = errors.joinToString("\n") { serverError(it.message) }
            throw if (errors.any { NetworkFailure.looksUnauthorized(it.message) }) {
                ServerUnauthorizedException(message)
            } else {
                ServerRejectedException(message)
            }
        }
        return data ?: throw ServerAnswerException("The server sent no data")
    }

internal suspend fun <D : Query.Data> ApolloAppClient.fetch(
    query: Query<D>,
    context: ExecutionContext = ExecutionContext.Empty,
): D = value.query(query).addExecutionContext(context).execute().dataOrRejected

internal suspend fun <D : Mutation.Data> ApolloAppClient.mutate(
    mutation: Mutation<D>,
    context: ExecutionContext = ExecutionContext.Empty,
): D = value.mutation(mutation).addExecutionContext(context).execute().dataOrRejected

internal fun <T : Any> T?.answered(action: String): T = this ?: throw ServerAnswerException("The server did not $action")

internal fun serverError(raw: String): String {
    val head = raw.substringBefore("\r\n\r\n").substringBefore("\n\tat ").trim()
    val wrapped = head.removePrefix("Exception while fetching data (")
    if (wrapped == head) return head
    val message = wrapped.substringAfter(") : ", "")
    return message.ifEmpty { wrapped }
}
