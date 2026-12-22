/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.source.model.MangaPage
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.service.SourceRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetSearchManga(
    private val sourceRepository: SourceRepository,
) {
    suspend fun await(
        source: Source,
        page: Int,
        searchTerm: String?,
        filters: List<SourceFilter>?,
    ): Result<MangaPage> =
        log.logged({ "Failed to get search results from ${source.displayName} on page $page with query '$searchTerm'" }) {
            sourceRepository.getSearchResults(source.id, page, searchTerm?.ifBlank { null }, filters)
        }

    suspend fun await(
        sourceId: Long,
        searchTerm: String?,
        page: Int,
        filters: List<SourceFilter>?,
    ): Result<MangaPage> =
        log.logged({ "Failed to get search results from $sourceId on page $page with query '$searchTerm'" }) {
            sourceRepository.getSearchResults(sourceId, page, searchTerm?.ifBlank { null }, filters)
        }

    companion object {
        private val log = logging()
    }
}
