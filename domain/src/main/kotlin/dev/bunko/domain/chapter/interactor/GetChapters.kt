/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.chapter.interactor

import dev.bunko.domain.ServerListeners
import dev.bunko.domain.base.logged
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.manga.model.Manga
import com.diamondedge.logging.logging
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.tatarka.inject.annotations.Inject

@Inject
class GetChapters(
    private val chapterRepository: ChapterRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun await(mangaId: Long): Result<List<Chapter>> =
        log.logged({ "Failed to get chapters for $mangaId" }) { chapterRepository.getChapters(mangaId) }

    suspend fun await(manga: Manga): Result<List<Chapter>> =
        log.logged({ "Failed to get chapters for ${manga.title}(${manga.id})" }) { chapterRepository.getChapters(manga.id) }

    suspend fun awaitEach(mangaIds: Collection<Long>): Map<Long, Result<List<Chapter>>> =
        coroutineScope {
            val lookups = Semaphore(PARALLEL_LOOKUPS)
            mangaIds.distinct()
                .map { id -> id to async { lookups.withPermit { await(id) } } }
                .associate { (id, lookup) -> id to lookup.await() }
        }

    fun asFlow(mangaId: Long): Flow<List<Chapter>> =
        serverListeners.combineMangaUpdates(
            flow { emit(chapterRepository.getChapters(mangaId)) },
            predicate = { ids -> mangaId in ids },
        )

    fun asFlow(manga: Manga): Flow<List<Chapter>> = asFlow(manga.id)

    companion object {
        private const val PARALLEL_LOOKUPS = 4
        private val log = logging()
    }
}
