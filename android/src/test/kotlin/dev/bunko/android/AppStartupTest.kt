/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import kotlin.test.assertTrue

@Config(sdk = [34], application = Application::class)
@RunWith(RobolectricTestRunner::class)
class AppStartupTest {
    @Test
    fun `the app starts and, in debug, builds its server clients off the main thread`() {
        val context = RuntimeEnvironment.getApplication()
        WorkManager.initialize(context, Configuration.Builder().build())
        val app = App()
        ReflectionHelpers.callInstanceMethod<Any>(app, "attach", ClassParameter.from(Context::class.java, context))

        app.onCreate()
        if (!BuildConfig.DEBUG) return

        val deadline = System.nanoTime() + 20_000_000_000L
        fun timings() = ShadowLog.getLogs().map { it.msg }.filter { "App.onCreate took" in it || "Server clients built" in it }
        while (timings().size < 2 && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        timings().forEach(::println)
        assertTrue(timings().any { "on the main thread" in it })
        assertTrue(timings().any { "off the main thread" in it })
    }
}
