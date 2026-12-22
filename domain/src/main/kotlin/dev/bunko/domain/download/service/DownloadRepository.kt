/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.service

import dev.bunko.domain.download.model.DownloadStatus
import dev.bunko.domain.download.model.DownloadUpdates
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    suspend fun startDownloading()

    suspend fun stopDownloading()

    suspend fun clearDownloadQueue()

    suspend fun queueChapterDownload(chapterId: Long)

    suspend fun stopChapterDownload(chapterId: Long)

    suspend fun reorderChapterDownload(
        chapterId: Long,
        to: Int,
    )

    suspend fun batchDownload(chapterIds: List<Long>)

    fun downloadSubscription(): Flow<DownloadUpdates>

    suspend fun downloadStatus(): DownloadStatus
}
