/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.global

import dev.bunko.data.util.answered
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.GetGlobalMetaQuery
import dev.bunko.data.graphql.SetGlobalMetaMutation
import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.base.MetaValues
import dev.bunko.domain.global.model.GlobalMeta
import dev.bunko.domain.global.service.GlobalRepository

class GlobalRepositoryImpl(
    private val apollo: ApolloAppClient,
) : GlobalRepository {
    override suspend fun getGlobalMeta(): GlobalMeta {
        val values = MetaValues.of(apollo.fetch(GetGlobalMetaQuery()).metas.nodes) { it.key to it.value }
        return GlobalMeta(historyClearedAt = values[MetaKey.HistoryClearedAt]?.toLongOrNull() ?: 0)
    }

    override suspend fun updateGlobalMeta(
        key: MetaKey,
        value: String,
    ) {
        apollo.mutate(SetGlobalMetaMutation(key.key, value)).setGlobalMeta.answered("save the setting")
    }
}
