/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.offline.service

import dev.bunko.domain.chapter.model.Chapter
import dev.bunko.domain.offline.model.OfflineChapterMeta
import okio.Path

interface OfflineChapterStore {
    fun isDownloaded(
        mangaId: Long,
        chapterId: Long,
    ): Boolean

    fun readMeta(
        mangaId: Long,
        chapterId: Long,
    ): OfflineChapterMeta?

    fun pagePath(
        mangaId: Long,
        chapterId: Long,
        index: Int,
    ): Path?

    fun hasPage(
        mangaId: Long,
        chapterId: Long,
        index: Int,
    ): Boolean = pagePath(mangaId, chapterId, index) != null

    fun chaptersOf(mangaId: Long): List<Chapter>

    fun all(): List<OfflineChapterMeta>

    fun sizeBytes(): Long

    fun writePage(
        mangaId: Long,
        chapterId: Long,
        index: Int,
        bytes: ByteArray,
    )

    fun commit(meta: OfflineChapterMeta)

    fun sweepTemp(
        mangaId: Long,
        chapterId: Long,
    )

    fun coverPath(mangaId: Long): Path?

    fun writeCover(
        mangaId: Long,
        bytes: ByteArray,
    )

    fun delete(
        mangaId: Long,
        chapterId: Long,
    )

    fun deleteSeriesIfEmpty(mangaId: Long)

    fun clear()
}
