package dev.bunko.domain.backup.service

import dev.bunko.domain.backup.model.BackupValidationResult
import dev.bunko.domain.backup.model.RestoreStatus
import io.ktor.client.request.HttpRequestBuilder
import kotlinx.coroutines.flow.Flow
import okio.Path
import okio.Source

interface BackupRepository {
    fun validateBackup(file: Path): Flow<BackupValidationResult>

    fun restoreBackup(file: Path): Flow<Pair<String, RestoreStatus?>>

    fun restoreStatus(id: String): Flow<RestoreStatus?>

    fun createBackup(
        includeCategories: Boolean,
        includeChapters: Boolean,
        block: HttpRequestBuilder.() -> Unit,
    ): Flow<Pair<String, Source>>
}
