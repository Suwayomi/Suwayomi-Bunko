/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import android.os.Looper
import dev.bunko.domain.backup.interactor.ExportBackupFile
import dev.bunko.domain.backup.interactor.ImportBackupFile
import dev.bunko.domain.backup.interactor.ValidateBackupFile
import dev.bunko.domain.backup.model.BackupValidationResult
import dev.bunko.domain.backup.model.MissingSource
import dev.bunko.domain.backup.model.RestoreState
import dev.bunko.domain.backup.model.RestoreStatus
import dev.bunko.domain.backup.service.BackupRepository
import dev.bunko.ui.unused
import dev.bunko.uicore.vm.ContextWrapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import okio.Buffer
import okio.Path
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class SettingsBackupViewModelTest {
    private val checked = CompletableDeferred<List<MissingSource>>()
    private var restores = 0

    private val repository = object : BackupRepository by unused() {
        override suspend fun validateBackup(file: Path) = BackupValidationResult(checked.await())

        override suspend fun restoreBackup(file: Path): Pair<String, RestoreStatus?> {
            restores++
            return "id" to RestoreStatus(RestoreState.SUCCESS, completed = 1, total = 1)
        }
    }

    private val viewModel = SettingsBackupViewModel(
        ValidateBackupFile(repository),
        ImportBackupFile(repository),
        ExportBackupFile(repository),
        CoroutineScope(Job()),
        ContextWrapper(RuntimeEnvironment.getApplication()),
    )

    private fun waitFor(status: Status) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (viewModel.restoreStatus.value == status) return
            Thread.sleep(10)
        }
        assertEquals(status, viewModel.restoreStatus.value)
    }

    @Test
    fun `the check of a backup shows as running until it is restored`() {
        viewModel.restoreFile(Buffer())
        assertEquals(Status.InProgress(null), viewModel.restoreStatus.value)

        checked.complete(emptyList())
        waitFor(Status.Success)
        assertEquals(1, restores)
    }

    @Test
    fun `nothing runs while missing sources are asked about`() {
        viewModel.restoreFile(Buffer())
        assertEquals(Status.InProgress(null), viewModel.restoreStatus.value)

        checked.complete(listOf(MissingSource(1, "A source")))
        waitFor(Status.Idle)
        assertEquals(0, restores)
    }
}
