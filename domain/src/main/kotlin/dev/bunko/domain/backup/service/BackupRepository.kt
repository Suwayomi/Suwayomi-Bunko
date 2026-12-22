package dev.bunko.domain.backup.service

import dev.bunko.domain.backup.model.BackupValidationResult
import dev.bunko.domain.backup.model.RestoreStatus
import io.ktor.client.request.HttpRequestBuilder
import okio.Path

interface BackupRepository {
    suspend fun validateBackup(file: Path): BackupValidationResult

    suspend fun restoreBackup(file: Path): Pair<String, RestoreStatus?>

    suspend fun restoreStatus(id: String): RestoreStatus?

    suspend fun createBackup(
        includeCategories: Boolean,
        includeChapters: Boolean,
        directory: Path,
        block: HttpRequestBuilder.() -> Unit,
    ): Path
}
