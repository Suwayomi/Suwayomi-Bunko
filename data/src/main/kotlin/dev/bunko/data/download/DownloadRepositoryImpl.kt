/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.data.download

import dev.bunko.data.util.dataOrRejected
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed

import dev.bunko.data.ApolloAppClient
import dev.bunko.data.graphql.ClearDownloaderMutation
import dev.bunko.data.graphql.DequeueChapterDownloadMutation
import dev.bunko.data.graphql.DownloadStatusChangedSubscription
import dev.bunko.data.graphql.DownloadStatusQuery
import dev.bunko.data.graphql.EnqueueChapterDownloadMutation
import dev.bunko.data.graphql.EnqueueChapterDownloadsMutation
import dev.bunko.data.graphql.ReorderChapterDownloadMutation
import dev.bunko.data.graphql.StartDownloaderMutation
import dev.bunko.data.graphql.StopDownloaderMutation
import dev.bunko.data.graphql.fragment.DownloadFragment
import dev.bunko.domain.download.model.DownloadChapter
import dev.bunko.domain.download.model.DownloadManga
import dev.bunko.domain.download.model.DownloadQueueItem
import dev.bunko.domain.download.model.DownloadState
import dev.bunko.domain.download.model.DownloadStatus
import dev.bunko.domain.download.model.DownloadUpdate
import dev.bunko.domain.download.model.DownloadUpdateType
import dev.bunko.domain.download.model.DownloadUpdates
import dev.bunko.domain.download.model.DownloaderState
import dev.bunko.domain.download.service.DownloadRepository
import dev.bunko.data.graphql.type.DownloaderState as GraphQLDownloaderState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepositoryImpl(
    private val apollo: ApolloAppClient,
) : DownloadRepository {
    override suspend fun startDownloading() {
        apollo.mutate(StartDownloaderMutation())
    }

    override suspend fun stopDownloading() {
        apollo.mutate(StopDownloaderMutation())
    }

    override suspend fun clearDownloadQueue() {
        apollo.mutate(ClearDownloaderMutation())
    }

    override suspend fun queueChapterDownload(chapterId: Long) {
        apollo.mutate(EnqueueChapterDownloadMutation(chapterId.toInt()))
    }

    override suspend fun stopChapterDownload(chapterId: Long) {
        apollo.mutate(DequeueChapterDownloadMutation(chapterId.toInt()))
    }

    override suspend fun reorderChapterDownload(
        chapterId: Long,
        to: Int,
    ) {
        apollo.mutate(ReorderChapterDownloadMutation(chapterId.toInt(), to))
    }

    override suspend fun batchDownload(chapterIds: List<Long>) {
        apollo.mutate(EnqueueChapterDownloadsMutation(chapterIds.map { it.toInt() }))
    }

    override fun downloadSubscription(): Flow<DownloadUpdates> =
        apollo.value.subscription(DownloadStatusChangedSubscription())
            .toFlow()
            .map {
                val data = it.dataOrRejected.downloadStatusChanged
                DownloadUpdates(
                    data.initial?.map { it.downloadFragment.toDownloadQueueItem() },
                    data.omittedUpdates,
                    data.state.toClient(),
                    data.updates.map { DownloadUpdate(it.type.sameNamed<DownloadUpdateType>(), it.download.downloadFragment.toDownloadQueueItem()) },
                )
            }

    override suspend fun downloadStatus(): DownloadStatus {
        val data = apollo.fetch(DownloadStatusQuery()).downloadStatus
        return DownloadStatus(data.state.toClient(), data.queue.map { it.downloadFragment.toDownloadQueueItem() })
    }

    companion object {
        fun DownloadFragment.toDownloadQueueItem(): DownloadQueueItem =
            DownloadQueueItem(
                position = this.position,
                progress = this.progress.toFloat(),
                state = state.sameNamed<DownloadState>() ?: DownloadState.ERROR,
                tries = this.tries,
                chapter = DownloadChapter(
                    chapter.id.toLong(),
                    chapter.name,
                    chapter.pageCount,
                ),
                manga = DownloadManga(
                    manga.id.toLong(),
                    manga.title,
                    manga.thumbnailUrl,
                    manga.thumbnailUrlLastFetched ?: 0,
                ),
            )

        fun GraphQLDownloaderState.toClient(): DownloaderState = sameNamed<DownloaderState>() ?: DownloaderState.STOPPED
    }
}
