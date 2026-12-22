/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources.browse

import dev.bunko.domain.category.interactor.CreateCategory
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.library.interactor.AddMangaToLibrary
import dev.bunko.domain.library.interactor.RemoveMangaFromLibrary
import dev.bunko.domain.manga.interactor.GetDuplicateLibraryManga
import dev.bunko.domain.manga.model.Manga
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Inject
import dev.bunko.domain.category.interactor.UpdateMangasCategories

/** Adds or removes a browsed title without opening it first. */
@Inject
class SourceLibraryActions(
    private val getCategories: GetCategories,
    private val addMangaToLibrary: AddMangaToLibrary,
    private val updateMangasCategories: UpdateMangasCategories,
    private val createCategory: CreateCategory,
    private val removeMangaFromLibrary: RemoveMangaFromLibrary,
    private val getDuplicateLibraryManga: GetDuplicateLibraryManga,
) {
    fun categories(
        scope: CoroutineScope,
        onError: suspend (Throwable) -> Unit,
    ): StateFlow<ImmutableList<Category>> =
        getCategories.asFlow(true)
            .map { it.toImmutableList() }
            .catch { onError(it) }
            .stateIn(scope, SharingStarted.Eagerly, persistentListOf())

    suspend fun duplicates(manga: Manga): ImmutableList<Manga> = getDuplicateLibraryManga.await(manga).getOrNull().orEmpty().toImmutableList()

    suspend fun add(
        manga: Manga,
        categories: List<Category>,
        onError: suspend (Throwable) -> Unit,
    ) {
        addMangaToLibrary.await(manga).onFailure {
            onError(it)
            return
        }
        updateMangasCategories.await(listOf(manga.id), add = categories.map { it.id }).onFailure { onError(it) }
    }

    suspend fun createCategory(
        name: String,
        onError: suspend (Throwable) -> Unit,
    ) = createCategory.await(name).onFailure { onError(it) }.getOrNull()

    suspend fun remove(
        manga: Manga,
        onError: suspend (Throwable) -> Unit,
    ) {
        removeMangaFromLibrary.await(listOf(manga.id)).onFailure { onError(it) }
    }
}
