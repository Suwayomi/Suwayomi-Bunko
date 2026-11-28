/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library

import dev.bunko.domain.category.interactor.AddMangaToCategory
import dev.bunko.domain.category.interactor.GetMangaCategories
import dev.bunko.domain.category.interactor.RemoveMangaFromCategory
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.chapter.interactor.GetChapters
import dev.bunko.domain.chapter.interactor.UpdateChapter
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.download.interactor.BatchChapterDownload
import me.tatarka.inject.annotations.Inject

@Inject
class LibraryBatchActions(
    private val getChapters: GetChapters,
    private val updateChapter: UpdateChapter,
    private val batchChapterDownload: BatchChapterDownload,
    private val getMangaCategories: GetMangaCategories,
    private val addMangaToCategory: AddMangaToCategory,
    private val removeMangaFromCategory: RemoveMangaFromCategory,
) {
    suspend fun setRead(
        mangaIds: Set<Long>,
        read: Boolean,
        onError: suspend (Throwable) -> Unit,
    ) {
        val chapters = chaptersOf(mangaIds, onError).filter { it.read != read }
        if (chapters.isEmpty()) return
        updateChapter.await(chapters, read = read, onError = onError)
    }

    suspend fun downloadUnread(
        mangaIds: Set<Long>,
        onError: suspend (Throwable) -> Unit,
    ) {
        val ids = chaptersOf(mangaIds, onError).filter { !it.read && !it.downloaded }.map { it.id }
        if (ids.isNotEmpty()) batchChapterDownload.await(ids, onError)
    }

    suspend fun sharedCategories(
        mangaIds: Set<Long>,
        onError: suspend (Throwable) -> Unit,
    ): List<Category>? =
        mangaIds
            .map { getMangaCategories.await(it, onError) ?: return null }
            .reduceOrNull { shared, next -> shared.filter { category -> next.any { it.id == category.id } } }

    suspend fun setCategories(
        mangaIds: Set<Long>,
        picked: List<Category>,
        old: List<Category>,
        onError: suspend (Throwable) -> Unit,
    ) {
        val pickedIds = picked.mapTo(HashSet()) { it.id }
        val oldIds = old.mapTo(HashSet()) { it.id }
        val added = pickedIds - oldIds
        val removed = oldIds - pickedIds
        if (added.isEmpty() && removed.isEmpty()) return
        mangaIds.forEach { mangaId ->
            val current = getMangaCategories.await(mangaId, onError)?.mapTo(HashSet()) { it.id } ?: return@forEach
            val wanted = (current - removed + added).orDefault()
            (current.orDefault() - wanted).forEach { removeMangaFromCategory.await(mangaId, it, onError) }
            (wanted - current.orDefault()).forEach { addMangaToCategory.await(mangaId, it, onError) }
        }
    }

    private fun Set<Long>.orDefault() = ifEmpty { setOf(DEFAULT_CATEGORY) }

    private suspend fun chaptersOf(
        mangaIds: Set<Long>,
        onError: suspend (Throwable) -> Unit,
    ): List<Chapter> = mangaIds.flatMap { getChapters.await(it, onError).orEmpty() }

    private companion object {
        const val DEFAULT_CATEGORY = 0L
    }
}
