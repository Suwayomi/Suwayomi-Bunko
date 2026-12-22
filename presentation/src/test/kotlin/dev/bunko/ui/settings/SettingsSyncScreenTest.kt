/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import cafe.adriel.voyager.navigator.Navigator
import dev.bunko.domain.sync.interactor.GetSyncSettings
import dev.bunko.domain.sync.interactor.GetSyncStatus
import dev.bunko.domain.sync.interactor.SetSyncSettings
import dev.bunko.domain.sync.interactor.StartSync
import dev.bunko.domain.sync.interactor.SyncWatch
import dev.bunko.domain.sync.model.SyncSettings
import dev.bunko.domain.sync.model.SyncState
import dev.bunko.domain.sync.model.SyncStatus
import dev.bunko.domain.sync.service.SyncRepository
import dev.bunko.ui.ViewModelComponent
import dev.bunko.ui.base.LocalViewModels
import dev.bunko.ui.base.navigation.BunkoScreenTransition
import dev.bunko.ui.unused
import dev.bunko.uicore.vm.ContextWrapper
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-mdpi")
class SettingsSyncScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private object Server : SyncRepository by unused() {
        var asked = 0

        override suspend fun getSettings() =
            SyncSettings(
                enabled = true,
                host = "http://sync.test",
                apiKey = "key",
                interval = kotlin.time.Duration.ZERO,
                manga = true,
                chapters = true,
                categories = true,
                history = true,
                tracking = true,
            )

        override suspend fun lastStatus(): SyncStatus {
            asked++
            return SyncStatus(SyncState.SUCCESS, startDate = 60_000, endDate = 90_000, errorMessage = null)
        }
    }

    private object ViewModels : ViewModelComponent by unused() {
        override val settingsSyncViewModel = {
            SettingsSyncViewModel(
                GetSyncSettings(Server),
                SetSyncSettings(Server),
                { scope -> SyncWatch(GetSyncStatus(Server), StartSync(Server), scope) },
                ContextWrapper(RuntimeEnvironment.getApplication()),
            )
        }
    }

    class SyncActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                CompositionLocalProvider(LocalViewModels provides ViewModels) {
                    MaterialTheme {
                        Navigator(SettingsSyncScreen()) { BunkoScreenTransition(it) }
                    }
                }
            }
        }
    }

    private fun pass(seconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun askedWithin(seconds: Int): Int {
        pass(0)
        val before = Server.asked
        repeat(seconds) { pass(1) }
        return Server.asked - before
    }

    @Test
    fun `nothing is asked in the background, not even after a rotation`() {
        val activity = Robolectric.buildActivity(SyncActivity::class.java).setup()
        assertEquals(2, askedWithin(20))
        activity.pause().stop()
        assertEquals(0, askedWithin(20))
        activity.restart().start().resume()
        assertEquals(2, askedWithin(20))

        activity.recreate()
        assertEquals(2, askedWithin(20))
        activity.pause().stop()
        assertEquals(0, askedWithin(20))
        activity.restart().start().resume()
        assertEquals(2, askedWithin(20))
        activity.pause().stop().destroy()
    }
}
