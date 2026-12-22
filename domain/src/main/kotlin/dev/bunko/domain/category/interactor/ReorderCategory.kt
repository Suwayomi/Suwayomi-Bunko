/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.category.service.CategoryRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class ReorderCategory(
    private val categoryRepository: CategoryRepository,
) {
    suspend fun await(
        categoryId: Long,
        position: Int,
    ): Result<Unit> =
        log.logged({ "Failed to move category $categoryId to $position" }) { categoryRepository.reorderCategory(categoryId, position) }

    companion object {
        private val log = logging()
    }
}
