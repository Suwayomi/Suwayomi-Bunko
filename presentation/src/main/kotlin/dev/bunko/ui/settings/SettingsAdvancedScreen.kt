/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.ListScreen
import dev.bunko.ui.base.toastFailure
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogMessage
import dev.bunko.ui.base.dialog.rememberDialogState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.core.lang.bytesIntoHumanReadable
import dev.bunko.core.lang.launchIO
import dev.bunko.domain.settings.interactor.ClearServerCache
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.domain.updates.service.UpdatePreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.ChapterCache
import dev.bunko.ui.base.ImageCache
import dev.bunko.ui.base.image.CACHE_LIMITS_MB
import dev.bunko.ui.base.image.cacheLimitBytes
import dev.bunko.domain.offline.OfflineChapters
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.viewModel
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import kotlinx.collections.immutable.toImmutableMap
import me.tatarka.inject.annotations.Inject

class SettingsAdvancedScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsAdvancedViewModel() }
        SettingsAdvancedScreenContent(
            updatesEnabled = vm.updatesEnabled,
            imageCacheSize = vm.imageCacheSize.collectAsStateWithLifecycle().value,
            clearImageCache = vm::clearImageCache,
            imageCacheLimit = vm.imageCacheLimit,
            chapterCacheSize = vm.chapterCacheSize.collectAsStateWithLifecycle().value,
            clearChapterCache = vm::clearChapterCache,
            chapterCacheLimit = vm.chapterCacheLimit,
            offlineSize = vm.offlineSize.collectAsStateWithLifecycle().value,
            clearOffline = vm::clearOffline,
            clearServerPages = vm::clearServerPages,
            clearServerThumbnails = vm::clearServerThumbnails,
        )
    }
}

@Inject
class SettingsAdvancedViewModel(
    updatePreferences: UpdatePreferences,
    uiPreferences: UiPreferences,
    private val imageCache: ImageCache,
    private val chapterCache: ChapterCache,
    private val offlineChapters: OfflineChapters,
    private val clearServerCache: ClearServerCache,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val updatesEnabled = updatePreferences.enabled().asStateFlow()

    val imageCacheLimit = uiPreferences.imageCacheLimit().asStateFlow()

    val chapterCacheLimit = uiPreferences.chapterCacheLimit().asStateFlow()

    private val measured = MutableStateFlow(0)

    val imageCacheSize = combine(measured, imageCache.appliedLimit) { _, _ -> }
        .map { imageCache.size.bytesIntoHumanReadable() }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    val chapterCacheSize = combine(measured, chapterCache.appliedLimit) { _, _ -> }
        .map { chapterCache.size.bytesIntoHumanReadable() }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    val offlineSize = combine(measured, offlineChapters.downloadedIds) { _, _ -> }
        .map { offlineChapters.store.sizeBytes().bytesIntoHumanReadable() }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    private fun remeasure() = measured.update { it + 1 }

    fun clearOffline() {
        val deleting = offlineChapters.deleteAll()
        scope.launch {
            deleting.join()
            remeasure()
        }
    }

    fun clearServerPages() = clearServer(pages = true, thumbnails = false)

    fun clearServerThumbnails() = clearServer(pages = false, thumbnails = true)

    private fun clearServer(
        pages: Boolean,
        thumbnails: Boolean,
    ) {
        scope.launchIO {
            clearServerCache.await(pages, thumbnails)
                .onSuccess { toast(MR.strings.server_cache_cleared.toPlatformString()) }
                .onFailure { toastFailure(it) }
        }
    }

    fun clearImageCache() {
        scope.launchIO {
            imageCache.clear()
            remeasure()
        }
    }

    fun clearChapterCache() {
        scope.launchIO {
            chapterCache.clear()
            remeasure()
        }
    }
}

@Composable
fun SettingsAdvancedScreenContent(
    updatesEnabled: PreferenceMutableStateFlow<Boolean>,
    imageCacheSize: String,
    clearImageCache: () -> Unit,
    imageCacheLimit: PreferenceMutableStateFlow<Int>,
    chapterCacheSize: String,
    clearChapterCache: () -> Unit,
    chapterCacheLimit: PreferenceMutableStateFlow<Int>,
    offlineSize: String,
    clearOffline: () -> Unit,
    clearServerPages: () -> Unit,
    clearServerThumbnails: () -> Unit,
) {
    val confirmOffline = rememberDialogState()
    AppDialog(
        state = confirmOffline,
        title = stringResource(MR.strings.offline_clear_all),
        confirm = DialogButton(stringResource(MR.strings.action_delete), onClick = clearOffline),
        dismissText = stringResource(MR.strings.action_cancel),
    ) {
        DialogMessage(stringResource(MR.strings.offline_clear_all_confirm))
    }
    ListScreen(stringResource(MR.strings.settings_advanced_screen)) {
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_updates))
        }
        item {
            SwitchPreference(preference = updatesEnabled, title = stringResource(MR.strings.update_checker))
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_device_storage))
        }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.clear_image_cache),
                subtitle = stringResource(MR.strings.clear_image_cache_sub, imageCacheSize),
                onClick = clearImageCache,
            )
        }
        item {
            CacheLimitPreference(imageCacheLimit, stringResource(MR.strings.image_cache_limit))
        }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.clear_chapter_cache),
                subtitle = stringResource(MR.strings.clear_chapter_cache_sub, chapterCacheSize),
                onClick = clearChapterCache,
            )
        }
        item {
            CacheLimitPreference(chapterCacheLimit, stringResource(MR.strings.chapter_cache_limit))
        }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.offline_clear_all),
                subtitle = stringResource(MR.strings.offline_clear_all_sub, offlineSize),
                onClick = confirmOffline::show,
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_server_storage))
        }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.server_clear_pages),
                subtitle = stringResource(MR.strings.server_clear_pages_sub),
                onClick = clearServerPages,
            )
        }
        item {
            PreferenceRow(
                title = stringResource(MR.strings.server_clear_thumbnails),
                subtitle = stringResource(MR.strings.server_clear_thumbnails_sub),
                onClick = clearServerThumbnails,
            )
        }
    }
}

@Composable
private fun CacheLimitPreference(
    limit: PreferenceMutableStateFlow<Int>,
    title: String,
) {
    val megabytes by limit.collectAsStateWithLifecycle()
    ChoicePreference(
        limit,
        remember { CACHE_LIMITS_MB.associateWith { cacheLimitBytes(it).bytesIntoHumanReadable() }.toImmutableMap() },
        title,
        stringResource(MR.strings.cache_limit_sub, cacheLimitBytes(megabytes).bytesIntoHumanReadable()),
    )
}
