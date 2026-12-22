/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.updates

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.util.answered
import dev.bunko.data.util.mutate
import dev.bunko.data.graphql.StopUpdateMutation
import dev.bunko.data.graphql.UpdateCategoryMutation
import dev.bunko.data.graphql.UpdateLibraryMutation
import dev.bunko.domain.updates.service.UpdatesRepository

class UpdatesRepositoryImpl(
    private val apollo: ApolloAppClient,
) : UpdatesRepository {
    override suspend fun updateLibrary() {
        apollo.mutate(UpdateLibraryMutation()).updateLibraryManga.answered("start the library update")
    }

    override suspend fun stopUpdate() {
        apollo.mutate(StopUpdateMutation())
    }

    override suspend fun updateCategory(categoryId: Long) {
        apollo.mutate(UpdateCategoryMutation(listOf(categoryId.toInt()))).updateCategoryManga.answered("start the category update")
    }
}
