package dev.bunko.data.backup

import dev.bunko.core.io.deleteTemp
import dev.bunko.core.lang.withIOContext
import dev.bunko.core.prefs.Preference
import dev.bunko.data.ApolloAppClient
import dev.bunko.data.server.LongCall
import dev.bunko.data.server.longCall
import dev.bunko.data.util.fetch
import dev.bunko.data.util.mutate
import dev.bunko.data.util.sameNamed
import dev.bunko.data.graphql.CreateBackupMutation
import dev.bunko.data.graphql.RestoreBackupMutation
import dev.bunko.data.graphql.RestoreStatusQuery
import dev.bunko.data.graphql.ValidateBackupQuery
import dev.bunko.data.graphql.fragment.RestoreStatusFragment
import dev.bunko.domain.backup.model.BackupValidationResult
import dev.bunko.domain.backup.model.MissingSource
import dev.bunko.domain.backup.model.RestoreState
import dev.bunko.domain.backup.model.RestoreStatus
import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.domain.server.Http
import dev.bunko.core.budget.MAX_BACKUP_BYTES
import dev.bunko.domain.server.copyCappedTo
import dev.bunko.domain.server.model.serverResource
import com.apollographql.apollo.api.DefaultUpload
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

class BackupRepositoryImpl(
    private val apollo: ApolloAppClient,
    private val http: Http,
    private val serverUrl: Preference<Url>,
) : BackupRepository {
    override suspend fun validateBackup(file: Path): BackupValidationResult =
        BackupValidationResult(
            missingSources = apollo.fetch(ValidateBackupQuery(file.toUpload()), LongCall)
                .validateBackup.missingSources.map { MissingSource(it.id, it.name) },
        )

    override suspend fun restoreBackup(file: Path): Pair<String, RestoreStatus?> {
        val restore = apollo.mutate(RestoreBackupMutation(file.toUpload()), LongCall).restoreBackup
        return restore.id to restore.status?.restoreStatusFragment?.toRestoreStatus()
    }

    override suspend fun restoreStatus(id: String): RestoreStatus? =
        apollo.fetch(RestoreStatusQuery(id)).restoreStatus?.restoreStatusFragment?.toRestoreStatus()

    override suspend fun createBackup(
        includeCategories: Boolean,
        includeChapters: Boolean,
        directory: Path,
        block: HttpRequestBuilder.() -> Unit,
    ): Path {
        val url = apollo.mutate(CreateBackupMutation(includeCategories, includeChapters), LongCall).createBackup.url
        return http.value.prepareGet(serverResource(serverUrl.get().toString(), url)) {
            longCall()
            block()
        }.execute { response ->
            val file = directory.resolve(backupFileName(response.headers[HttpHeaders.ContentDisposition]))
            try {
                withIOContext { FileSystem.SYSTEM.sink(file).buffer().use { response.copyCappedTo(it, MAX_BACKUP_BYTES) } }
            } catch (e: Throwable) {
                file.deleteTemp()
                throw e
            }
            file
        }
    }

    companion object {
        private fun Path.toUpload() =
            DefaultUpload.Builder()
                .content { sink -> FileSystem.SYSTEM.source(this).use(sink::writeAll) }
                .fileName("backup.tachibk")
                .contentType("application/octet-stream")
                .build()

        private fun RestoreStatusFragment.toRestoreStatus() =
            RestoreStatus(
                state.sameNamed<RestoreState>() ?: RestoreState.UNKNOWN,
                mangaProgress,
                totalManga,
            )
    }
}

internal fun backupFileName(contentDisposition: String?): String {
    val name = contentDisposition
        ?.substringAfter("filename=", "")
        ?.substringAfterLast('/')
        ?.substringAfterLast('\\')
        ?.trim()
        ?.trim('"')
        ?.trim()
        .orEmpty()
    return name.takeIf { it.isNotBlank() && it != "." && it != ".." }
        ?: "bunko_backup_${System.currentTimeMillis()}.tachibk"
}
