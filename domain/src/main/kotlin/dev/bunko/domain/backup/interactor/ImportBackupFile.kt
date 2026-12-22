/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.backup.interactor

import dev.bunko.domain.backup.model.RestoreState
import dev.bunko.domain.backup.model.RestoreStatus
import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.domain.base.logged
import com.diamondedge.logging.logging
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.last
import me.tatarka.inject.annotations.Inject
import okio.Path
import kotlin.time.Duration.Companion.seconds

@Inject
class ImportBackupFile(
    private val backupRepository: BackupRepository,
) {
    suspend fun await(file: Path): Result<Pair<String, RestoreStatus>> =
        log.logged({ "Failed to import backup ${file.name}" }) { asFlow(file).last() }

    fun asFlow(file: Path): Flow<Pair<String, RestoreStatus>> =
        flow {
            val (id, started) = backupRepository.restoreBackup(file)
            emitAll(progressOf(id, started).map { id to it })
        }

    private fun progressOf(
        id: String,
        started: RestoreStatus?,
    ): Flow<RestoreStatus> =
        flow {
            var status = started
            while (status != null && !status.state.isFinished) {
                if (status.state.isKnownProgress) emit(status)
                delay(POLL_INTERVAL)
                status = backupRepository.restoreStatus(id)
            }
            emit(status ?: RestoreStatus(RestoreState.UNKNOWN, completed = 0, total = 0))
        }

    private val RestoreState.isFinished
        get() = this == RestoreState.SUCCESS || this == RestoreState.FAILURE

    private val RestoreState.isKnownProgress
        get() = this != RestoreState.IDLE && this != RestoreState.UNKNOWN

    companion object {
        private val log = logging()
        private val POLL_INTERVAL = 1.seconds
    }
}
