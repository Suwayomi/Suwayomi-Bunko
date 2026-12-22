/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.download.service.DownloadRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class BatchChapterDownload(
    private val downloadRepository: DownloadRepository,
) {
    suspend fun await(chapterIds: List<Long>): Result<Unit> =
        log.logged({ "Failed to queue chapters $chapterIds for a download" }) { downloadRepository.batchDownload(chapterIds) }

    suspend fun await(vararg chapterIds: Long): Result<Unit> = await(chapterIds.asList())

    companion object {
        private val log = logging()
    }
}
