/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.backup.interactor

import dev.bunko.domain.backup.model.BackupValidationResult
import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.domain.base.logged
import com.diamondedge.logging.logging
import me.tatarka.inject.annotations.Inject
import okio.Path

@Inject
class ValidateBackupFile(
    private val backupRepository: BackupRepository,
) {
    suspend fun await(file: Path): Result<BackupValidationResult> =
        log.logged({ "Failed to validate backup ${file.name}" }) { backupRepository.validateBackup(file) }

    companion object {
        private val log = logging()
    }
}
