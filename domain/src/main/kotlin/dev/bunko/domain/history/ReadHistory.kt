/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.history

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.chapter.model.ReadHistoryPage
import dev.bunko.domain.chapter.service.ChapterRepository
import dev.bunko.domain.global.service.GlobalRepository
import dev.bunko.domain.base.logged
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class ReadHistory(
    private val chapterRepository: ChapterRepository,
    private val globalRepository: GlobalRepository,
    private val serverListeners: ServerListeners,
) {
    suspend fun clearedAt(): Result<Long> =
        log.logged({ "Failed to read when history was cleared" }) { globalRepository.getGlobalMeta().historyClearedAt }

    suspend fun page(
        clearedAt: Long,
        offset: Int,
        count: Int = PAGE_SIZE,
    ): Result<ReadHistoryPage> =
        log.logged({ "Failed to get read history at $offset" }) {
            val page = chapterRepository.getReadHistory(clearedAt, count, offset)
            page.copy(entries = page.entries.filter { it.chapter.isVisibleInHistory() })
        }

    suspend fun remove(chapter: Chapter): Result<Unit> {
        val readAt = chapter.lastReadAt ?: return Result.success(Unit)
        return log.logged({ "Failed to hide chapter ${chapter.id} from history" }) {
            chapterRepository.updateChapterMeta(chapter.id, MetaKey.HistoryHiddenAt, readAt.toString())
            serverListeners.updateManga(chapter.mangaId)
        }
    }

    suspend fun clear(newestReadAt: Long): Result<Unit> =
        log.logged({ "Failed to clear history" }) {
            globalRepository.updateGlobalMeta(MetaKey.HistoryClearedAt, newestReadAt.toString())
        }

    companion object {
        private val log = logging()
        const val PAGE_SIZE = 50
    }
}

fun Chapter.isVisibleInHistory(): Boolean = (lastReadAt ?: 0L) > meta.historyHiddenAt
