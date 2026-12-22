/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import me.tatarka.inject.annotations.Inject

@Inject
class GetCategories(
    private val categoryRepository: CategoryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(dropDefault: Boolean = false): Result<List<Category>> =
        log.logged({ "Failed to get categories" }) { categoryRepository.getCategories().first().dropDefault(dropDefault) }

    fun asFlow(
        dropDefault: Boolean = false,
        cacheFirst: Boolean = false,
    ): Flow<List<Category>> =
        serverListeners.combineCategoryManga(
            categoryRepository.getCategories(),
            cached = if (cacheFirst) categoryRepository.getCategories(cacheFirst = true) else null,
        ).map { it.dropDefault(dropDefault) }

    private fun List<Category>.dropDefault(drop: Boolean) = if (drop) withoutDefault() else this

    companion object {
        private val log = logging()
    }
}

fun List<Category>.withoutDefault(): List<Category> = filterNot { it.id == Category.DEFAULT_ID }
