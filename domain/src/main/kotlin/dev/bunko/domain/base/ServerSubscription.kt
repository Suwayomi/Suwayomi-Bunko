/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import kotlinx.coroutines.flow.Flow

interface ServerSubscription {
    val name: String

    fun subscription(): Flow<Unit>

    fun connecting(
        stalled: Boolean,
        failure: Throwable?,
    )
}
