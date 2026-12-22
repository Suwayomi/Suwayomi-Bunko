/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.backup.interactor

import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.domain.base.logged
import com.diamondedge.logging.logging
import io.ktor.client.request.HttpRequestBuilder
import me.tatarka.inject.annotations.Inject
import okio.Path

@Inject
class ExportBackupFile(
    private val backupRepository: BackupRepository,
) {
    suspend fun await(
        includeCategories: Boolean,
        includeChapters: Boolean,
        directory: Path,
        block: HttpRequestBuilder.() -> Unit = {},
    ): Result<Path> =
        log.logged({ "Failed to export backup" }) {
            backupRepository.createBackup(includeCategories, includeChapters, directory, block)
        }

    companion object {
        private val log = logging()
    }
}
