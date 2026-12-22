/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.sync.model

data class SyncStatus(
    val state: SyncState,
    val startDate: Long,
    val endDate: Long?,
    val errorMessage: String?,
) {
    val isRunning: Boolean
        get() = state != SyncState.SUCCESS && state != SyncState.ERROR && state != SyncState.UNKNOWN
}

enum class SyncState {
    STARTED,
    CREATING_BACKUP,
    DOWNLOADING,
    MERGING,
    UPLOADING,
    RESTORING,
    SUCCESS,
    ERROR,
    UNKNOWN,
}
