/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.updates.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.updates.service.UpdatesRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class UpdateCategory(
    private val updatesRepository: UpdatesRepository,
) {
    suspend fun await(categoryId: Long): Result<Unit> =
        log.logged({ "Failed to update category $categoryId" }) { updatesRepository.updateCategory(categoryId) }

    suspend fun await(category: Category): Result<Unit> =
        log.logged({ "Failed to update category ${category.name}(${category.id})" }) { updatesRepository.updateCategory(category.id) }

    companion object {
        private val log = logging()
    }
}
