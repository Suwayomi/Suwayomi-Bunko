/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.service.SourceRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetLatestManga(
    private val sourceRepository: SourceRepository,
) {
    suspend fun await(
        source: Source,
        page: Int,
    ): Result<MangaPage> =
        log.logged({ "Failed to get latest manga from ${source.displayName} on page $page" }) { sourceRepository.getLatestManga(source.id, page) }

    suspend fun await(
        sourceId: Long,
        page: Int,
    ): Result<MangaPage> = log.logged({ "Failed to get latest manga from $sourceId on page $page" }) { sourceRepository.getLatestManga(sourceId, page) }

    companion object {
        private val log = logging()
    }
}
