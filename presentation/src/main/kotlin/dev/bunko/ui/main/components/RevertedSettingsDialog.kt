/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.domain.migration.model.RevertedSetting
import dev.bunko.domain.migration.model.StoredSetting
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.rememberDialogState
import dev.bunko.ui.reader.readerModeLabel
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource

internal fun StoredSetting.place(): List<StringResource> =
    when (this) {
        StoredSetting.LibraryFilterDownloaded -> listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_downloaded)
        StoredSetting.LibraryFilterUnread -> listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_unread)
        StoredSetting.LibraryFilterCompleted -> listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_completed)
        StoredSetting.LibraryFilterStarted -> listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_started)
        StoredSetting.LibraryFilterBookmarked -> listOf(MR.strings.location_library, MR.strings.action_filter, MR.strings.filter_bookmarked)
        StoredSetting.LibrarySort -> listOf(MR.strings.location_library, MR.strings.library_sort)
        StoredSetting.LibraryDisplayMode -> listOf(MR.strings.location_library, MR.strings.library_display)
        StoredSetting.ChapterListDefaults -> listOf(MR.strings.settings_library, MR.strings.chapter_list_defaults)
        StoredSetting.ThemeMode -> listOf(MR.strings.settings_appearance, MR.strings.theme)
        StoredSetting.StartScreen -> listOf(MR.strings.settings_general, MR.strings.start_screen)
        StoredSetting.ReaderModes -> listOf(MR.strings.settings_reader, MR.strings.reader_modes)
        StoredSetting.ReaderModeDirection -> listOf(MR.strings.settings_reader, MR.strings.direction)
        StoredSetting.ReaderModeImageScale -> listOf(MR.strings.settings_reader, MR.strings.image_scale)
        StoredSetting.ReaderModeNavigation -> listOf(MR.strings.settings_reader, MR.strings.navigation_mode)
        StoredSetting.ReaderTapInvert -> listOf(MR.strings.settings_reader, MR.strings.reader_tap_invert)
        StoredSetting.ReaderBackground -> listOf(MR.strings.settings_reader, MR.strings.reader_background)
        StoredSetting.ReaderImageSaveTarget -> listOf(MR.strings.settings_reader, MR.strings.image_save_target)
        StoredSetting.DiscordStatus -> listOf(MR.strings.discord, MR.strings.discord_status)
        StoredSetting.ServerProxy -> listOf(MR.strings.settings_server_screen, MR.strings.server_proxy)
        StoredSetting.ServerAuth -> listOf(MR.strings.settings_server_screen, MR.strings.auth_method)
        StoredSetting.SourcesDisplayMode -> listOf(MR.strings.location_sources, MR.strings.display_mode)
        StoredSetting.MigrationSources -> listOf(MR.strings.location_migration, MR.strings.migrate_config_sources)
        StoredSetting.ServerSignIn -> listOf(MR.strings.settings_server_screen, MR.strings.authentication, MR.strings.sign_in)
        StoredSetting.ThemeColors -> listOf(MR.strings.settings_appearance, MR.strings.theme_colors)
    }

internal const val PLACE_SEPARATOR = " › "

@Composable
private fun revertedSettingLabel(entry: RevertedSetting): String {
    val parts = entry.setting.place().map { stringResource(it) }.toMutableList()
    entry.readerMode?.let { parts.add(1, readerModeLabel(it)) }
    return parts.joinToString(PLACE_SEPARATOR)
}

@Composable
fun RevertedSettingsDialog(
    reverted: List<RevertedSetting>,
    onDismiss: () -> Unit,
) {
    val state = rememberDialogState(showing = true)
    AppDialog(
        state = state,
        title = stringResource(MR.strings.reverted_settings_title),
        dismissText = stringResource(MR.strings.action_ok),
        onDismiss = onDismiss,
    ) {
        Column(DialogContentPadding.verticalScroll(rememberScrollState())) {
            Text(stringResource(MR.strings.reverted_settings_text))
            reverted.forEach { entry ->
                Text("• " + revertedSettingLabel(entry), Modifier.padding(start = 8.dp, top = 4.dp))
            }
            if (reverted.any { it.setting.needsLogin }) {
                Text(stringResource(MR.strings.reverted_settings_login), Modifier.padding(top = 12.dp))
            }
        }
    }
}
