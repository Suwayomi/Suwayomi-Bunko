/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.category.service

import dev.bunko.domain.category.model.Category
import dev.bunko.domain.manga.model.Manga
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    suspend fun getMangaCategories(mangaId: Long): List<Category>

    suspend fun updateMangasCategories(
        mangaIds: Collection<Long>,
        add: Collection<Long>,
        remove: Collection<Long>,
    )

    fun getCategories(cacheFirst: Boolean = false): Flow<List<Category>>

    suspend fun createCategory(name: String): Category

    suspend fun modifyCategory(
        categoryId: Long,
        name: String,
    )

    suspend fun reorderCategory(
        categoryId: Long,
        position: Int,
    )

    suspend fun deleteCategory(categoryId: Long)

    fun getMangaFromCategory(
        categoryId: Long,
        cacheFirst: Boolean = false,
    ): Flow<List<Manga>>
}
