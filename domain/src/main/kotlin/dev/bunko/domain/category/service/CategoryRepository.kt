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
    fun getMangaCategories(mangaId: Long): Flow<List<Category>>

    fun addMangaToCategory(
        mangaId: Long,
        categoryId: Long,
    ): Flow<Unit>

    fun removeMangaFromCategory(
        mangaId: Long,
        categoryId: Long,
    ): Flow<Unit>

    fun getCategories(cacheFirst: Boolean = false): Flow<List<Category>>

    fun createCategory(name: String): Flow<Category>

    fun modifyCategory(
        categoryId: Long,
        name: String,
    ): Flow<Unit>

    fun reorderCategory(
        categoryId: Long,
        position: Int,
    ): Flow<Unit>

    fun deleteCategory(categoryId: Long): Flow<Unit>

    fun getMangaFromCategory(
        categoryId: Long,
        cacheFirst: Boolean = false,
    ): Flow<List<Manga>>

    fun updateCategoryMeta(
        categoryId: Long,
        key: String,
        value: String,
    ): Flow<Unit>
}
