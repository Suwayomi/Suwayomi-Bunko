/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class DeleteCategory(
    private val categoryRepository: CategoryRepository,
) {
    suspend fun await(categoryId: Long): Result<Unit> =
        log.logged({ "Failed to delete category $categoryId" }) { categoryRepository.deleteCategory(categoryId) }

    suspend fun await(category: Category): Result<Unit> =
        log.logged({ "Failed to delete category ${category.name}" }) { categoryRepository.deleteCategory(category.id) }

    companion object {
        private val log = logging()
    }
}
