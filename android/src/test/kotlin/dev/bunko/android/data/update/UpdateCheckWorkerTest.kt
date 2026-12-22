/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android.data.update

import android.app.Application
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.testing.TestListenableWorkerBuilder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs

@Config(sdk = [34], application = Application::class)
@RunWith(RobolectricTestRunner::class)
class UpdateCheckWorkerTest {
    @Test
    fun `WorkManager builds the update check from the class name it stored`() {
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>().build()
        assertEquals(STORED_NAME, request.workSpec.workerClassName)

        val worker = TestListenableWorkerBuilder.from(RuntimeEnvironment.getApplication(), request).build()

        assertIs<UpdateCheckWorker>(worker)
    }

    private companion object {
        const val STORED_NAME = "dev.bunko.android.data.update.UpdateCheckWorker"
    }
}
