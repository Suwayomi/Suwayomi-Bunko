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
class ModifyCategory(
    private val categoryRepository: CategoryRepository,
) {
    suspend fun await(
        categoryId: Long,
        name: String,
    ): Result<Unit> =
        log.logged({ "Failed to modify category $categoryId with options: name=$name" }) {
            categoryRepository.modifyCategory(categoryId = categoryId, name = name)
        }

    suspend fun await(
        category: Category,
        name: String? = null,
    ): Result<Unit> =
        log.logged({ "Failed to modify category ${category.name} with options: name=$name" }) {
            categoryRepository.modifyCategory(categoryId = category.id, name = name ?: category.name)
        }

    companion object {
        private val log = logging()
    }
}
