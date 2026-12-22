/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.source.model.Source
import dev.bunko.domain.source.model.sourcepreference.SourcePreference
import dev.bunko.domain.source.service.SourceRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class GetSourceSettings(
    private val sourceRepository: SourceRepository,
) {
    suspend fun await(source: Source): Result<List<SourcePreference>> =
        log.logged({ "Failed to get source settings for ${source.displayName}" }) { sourceRepository.getSourceSettings(source.id) }

    suspend fun await(sourceId: Long): Result<List<SourcePreference>> = log.logged({ "Failed to get source settings for $sourceId" }) { sourceRepository.getSourceSettings(sourceId) }

    companion object {
        private val log = logging()
    }
}
