/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetMangaCategories(
    private val categoryRepository: CategoryRepository,
) {
    suspend fun await(mangaId: Long): Result<List<Category>> =
        log.logged({ "Failed to get categories for $mangaId" }) { categoryRepository.getMangaCategories(mangaId) }

    suspend fun await(manga: Manga): Result<List<Category>> =
        log.logged({ "Failed to get categories for ${manga.title}(${manga.id})" }) { categoryRepository.getMangaCategories(manga.id) }

    companion object {
        private val log = logging()
    }
}
