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
import me.tatarka.inject.annotations.Inject

@Inject
class CreateCategory(
    private val categoryRepository: CategoryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(name: String): Result<Category> =
        log.logged({ "Failed to create category $name" }) {
            categoryRepository.createCategory(name).also { serverListeners.updateCategoryManga(it.id) }
        }

    companion object {
        private val log = logging()
    }
}
