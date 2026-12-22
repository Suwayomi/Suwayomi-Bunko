/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.global.service

import dev.bunko.domain.base.MetaKey
import dev.bunko.domain.global.model.GlobalMeta

interface GlobalRepository {
    suspend fun getGlobalMeta(): GlobalMeta

    suspend fun updateGlobalMeta(
        key: MetaKey,
        value: String,
    )
}
