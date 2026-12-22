/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import com.diamondedge.logging.logging
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import me.tatarka.inject.annotations.Inject

@Inject
class UpdateMangasCategories(
    private val categoryRepository: CategoryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(
        mangaIds: Collection<Long>,
        add: Collection<Long> = emptyList(),
        remove: Collection<Long> = emptyList(),
    ): Result<Unit> =
        log.logged({ "Failed to change the categories of $mangaIds (add $add, remove $remove)" }) {
            val added = add.filter { it != Category.DEFAULT_ID }.distinct()
            val removed = remove.filter { it != Category.DEFAULT_ID }.distinct()
            if (mangaIds.isNotEmpty() && (added.isNotEmpty() || removed.isNotEmpty())) {
                categoryRepository.updateMangasCategories(mangaIds, added, removed)
            }
            (added + removed + Category.DEFAULT_ID).distinct().forEach(serverListeners::updateCategoryManga)
        }

    companion object {
        private val log = logging()
    }
}
