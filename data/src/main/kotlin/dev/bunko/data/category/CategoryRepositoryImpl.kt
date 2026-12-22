/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.category

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.CreateCategoryMutation
import dev.bunko.data.graphql.DeleteCategoryMutation
import dev.bunko.data.graphql.GetCategoriesQuery
import dev.bunko.data.graphql.GetCategoryMangaQuery
import dev.bunko.data.graphql.GetMangaCategoriesQuery
import dev.bunko.data.graphql.ModifyCategoryMutation
import dev.bunko.data.graphql.ReorderCategoryMutation
import dev.bunko.data.graphql.UpdateMangasCategoriesMutation
import dev.bunko.data.graphql.fragment.CategoryFragment
import dev.bunko.data.manga.MangaRepositoryImpl.Companion.toManga
import dev.bunko.data.util.answered
import dev.bunko.data.util.dataOrRejected
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.toFlowWithCache
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import dev.bunko.domain.manga.model.Manga
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CategoryRepositoryImpl(
    private val apollo: ApolloAppClient,
) : CategoryRepository {
    override suspend fun getMangaCategories(mangaId: Long): List<Category> =
        apollo.fetch(GetMangaCategoriesQuery(mangaId.toInt()))
            .manga.categories.nodes.map { it.categoryFragment.toCategory() }

    override suspend fun updateMangasCategories(
        mangaIds: Collection<Long>,
        add: Collection<Long>,
        remove: Collection<Long>,
    ) {
        val ids = { values: Collection<Long> -> values.map { it.toInt() } }
        apollo.mutate(UpdateMangasCategoriesMutation(ids(mangaIds), ids(add), ids(remove)))
            .updateMangasCategories.answered("change the categories")
    }

    override fun getCategories(cacheFirst: Boolean): Flow<List<Category>> =
        apollo.value.query(GetCategoriesQuery())
            .toFlowWithCache(cacheFirst)
            .map { response ->
                response.dataOrRejected.categories.nodes
                    .filterNot { it.categoryFragment.id == 0 && it.categoryFragment.mangas.totalCount == 0 }
                    .map { it.categoryFragment.toCategory() }
            }

    override suspend fun createCategory(name: String): Category =
        apollo.mutate(CreateCategoryMutation(name))
            .createCategory.answered("create the category")
            .category.categoryFragment.toCategory()

    override suspend fun modifyCategory(
        categoryId: Long,
        name: String,
    ) {
        apollo.mutate(ModifyCategoryMutation(categoryId.toInt(), name)).updateCategory.answered("rename the category")
    }

    override suspend fun reorderCategory(
        categoryId: Long,
        position: Int,
    ) {
        apollo.mutate(ReorderCategoryMutation(categoryId.toInt(), position)).updateCategoryOrder.answered("move the category")
    }

    override suspend fun deleteCategory(categoryId: Long) {
        apollo.mutate(DeleteCategoryMutation(categoryId.toInt())).deleteCategory.answered("delete the category")
    }

    override fun getMangaFromCategory(
        categoryId: Long,
        cacheFirst: Boolean,
    ): Flow<List<Manga>> =
        apollo.value.query(GetCategoryMangaQuery(categoryId.toInt()))
            .toFlowWithCache(cacheFirst)
            .map { response ->
                response.dataOrRejected.category.mangas.nodes.map { it.libraryMangaFragment.toManga() }.filter { it.inLibrary }
            }

    companion object {
        internal fun CategoryFragment.toCategory(): Category =
            Category(
                id = id.toLong(),
                order = order,
                name = name,
                default = default,
                size = mangas.totalCount,
            )
    }
}
