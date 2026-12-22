/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.bunko.android.data.notification.Notifications
import dev.bunko.android.data.download.AndroidDownloadService
import dev.bunko.android.data.library.AndroidLibraryService
import dev.bunko.android.data.offline.OfflineDownloadService
import dev.bunko.android.data.update.UpdateCheckWorker
import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.getAsFlow
import dev.bunko.domain.discord.PresenceLabels
import dev.bunko.domain.ui.model.ThemeMode
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.desc.desc
import dev.icerock.moko.resources.format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import com.diamondedge.logging.logging
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.Locale
import kotlin.time.TimeSource
import dev.bunko.data.server.followDeviceNetwork
import dev.bunko.ui.base.offline.toastFailures

class App :
    Application(),
    DefaultLifecycleObserver {
    override fun onCreate() {
        val started = TimeSource.Monotonic.markNow()
        super<Application>.onCreate()

        if (BuildConfig.DEBUG) {
            System.setProperty("kotlinx.coroutines.debug", "on")
        }

        val processLifecycle = ProcessLifecycleOwner.get()
        processLifecycle.lifecycle.addObserver(this)
        val processScope = processLifecycle.lifecycleScope

        val appComponent = AppComponent.getInstance(this)
        val migratedFrom = runCatching { appComponent.migrations.runMigrations() }
            .onFailure { android.util.Log.e("App", "Preference migration failed", it) }
            .getOrNull()
        if (migratedFrom != null) {
            UpdateCheckWorker.setupTask(this)
        }

        setupNotificationChannels(migratedFrom)

        appComponent.serverReachability.followDeviceNetwork(this)

        appComponent.uiPreferences.themeMode()
            .getAsFlow {
                AppCompatDelegate.setDefaultNightMode(
                    when (it) {
                        ThemeMode.System -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                        ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
                        ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
                    },
                )
            }
            .launchIn(processScope)

        setupAppLanguage(appComponent.uiPreferences.language(), processScope)

        processScope.launch(Dispatchers.Default) {
            val building = TimeSource.Monotonic.markNow()
            appComponent.discordPresence.start(
                scope = processScope,
                foreground = foreground,
                labels = {
                    PresenceLabels(
                        appName = MR.strings.app_name.desc().toString(this@App),
                        browsing = MR.strings.discord_presence_browsing.desc().toString(this@App),
                        chapter = { MR.strings.discord_presence_chapter.format(it).toString(this@App) },
                    )
                },
            )
            appComponent.offlineChapters.toastFailures(processScope, appComponent.contextWrapper)
            appComponent.offlineChapters.active
                .filter { it }
                .onEach { OfflineDownloadService.start(this@App) }
                .launchIn(processScope)
            appComponent.downloadService.isDownloading
                .filter { it }
                .onEach { AndroidDownloadService.start(this@App) }
                .launchIn(processScope)
            appComponent.libraryUpdateService.isUpdating
                .filter { it }
                .onEach { AndroidLibraryService.start(this@App) }
                .launchIn(processScope)
            appComponent.serverSubscriptions.start(processScope, foreground)
            if (BuildConfig.DEBUG) log.info { "Server clients built in ${building.elapsedNow()}, off the main thread" }
        }
        if (BuildConfig.DEBUG) log.info { "App.onCreate took ${started.elapsedNow()} on the main thread" }
    }

    private val foreground = MutableStateFlow(false)

    override fun onStart(owner: LifecycleOwner) {
        foreground.value = true
    }

    override fun onStop(owner: LifecycleOwner) {
        foreground.value = false
    }

    private fun setupNotificationChannels(migratedFrom: Int?) {
        try {
            if (migratedFrom != null) Notifications.deleteLegacyChannels(this, migratedFrom)
            Notifications.createChannels(this)
        } catch (e: Exception) {
            log.error(e) { "Failed to modify notification channels" }
        }
    }

    private fun setupAppLanguage(
        languagePref: Preference<String>,
        scope: CoroutineScope,
    ) {
        languagePref
            .getAsFlow {
                if (languagePref.isSet() && languagePref.defaultValue() != it) {
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.create(
                            Locale.forLanguageTag(it),
                            Locale.forLanguageTag("en"),
                        ),
                    )
                } else if (
                    AppCompatDelegate.getApplicationLocales().isEmpty.not() &&
                    languagePref.isSet() &&
                    it == languagePref.defaultValue()
                ) {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                }
            }
            .launchIn(scope)
    }

    private companion object {
        private val log = logging()
    }
}
