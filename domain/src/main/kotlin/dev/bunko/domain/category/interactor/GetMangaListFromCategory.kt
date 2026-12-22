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
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import me.tatarka.inject.annotations.Inject

@Inject
class GetMangaListFromCategory(
    private val categoryRepository: CategoryRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(categoryId: Long): Result<List<Manga>> =
        log.logged({ "Failed to get manga list from category $categoryId" }) {
            categoryRepository.getMangaFromCategory(categoryId).first()
        }

    suspend fun await(category: Category): Result<List<Manga>> =
        log.logged({ "Failed to get manga list from category ${category.name}" }) {
            categoryRepository.getMangaFromCategory(category.id).first()
        }

    fun asFlow(categoryId: Long): Flow<List<Manga>> =
        serverListeners.combineCategoryManga(
            categoryRepository.getMangaFromCategory(categoryId),
            predicate = { categoryId == it },
        )

    fun asFlow(
        category: Category,
        holdsManga: (suspend (List<Long>) -> Boolean)? = null,
        cacheFirst: Boolean = false,
    ): Flow<List<Manga>> =
        serverListeners.combineCategoryManga(
            categoryRepository.getMangaFromCategory(category.id),
            cached = if (cacheFirst) categoryRepository.getMangaFromCategory(category.id, cacheFirst = true) else null,
            predicate = { category.id == it },
            holdsManga = holdsManga,
        )

    companion object {
        private val log = logging()
    }
}
