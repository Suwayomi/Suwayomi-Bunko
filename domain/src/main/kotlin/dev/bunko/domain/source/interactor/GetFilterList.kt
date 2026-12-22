/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcefilters.SourceFilter
import dev.bunko.domain.source.service.SourceRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetFilterList(
    private val sourceRepository: SourceRepository,
) {
    suspend fun await(source: Source): Result<List<SourceFilter>> =
        log.logged({ "Failed to get filter list for ${source.displayName}" }) { sourceRepository.getFilterList(source.id) }

    suspend fun await(sourceId: Long): Result<List<SourceFilter>> = log.logged({ "Failed to get filter list for $sourceId" }) { sourceRepository.getFilterList(sourceId) }

    companion object {
        private val log = logging()
    }
}
