/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.source.interactor

import dev.bunko.domain.base.logged
import dev.bunko.domain.source.model.sourcepreference.SourcePreference
import dev.bunko.domain.source.service.SourceRepository
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject

@Inject
class SetSourceSetting(
    private val sourceRepository: SourceRepository,
) {
    suspend fun await(
        sourceId: Long,
        sourcePreference: SourcePreference,
    ): Result<Unit> =
        log.logged({ "Failed to set setting for $sourceId with index = ${sourcePreference.position}" }) {
            sourceRepository.setSourceSetting(sourceId, sourcePreference)
        }

    companion object {
        private val log = logging()
    }
}
