/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.migration.model

import kotlinx.serialization.Serializable

@Serializable
enum class StoredSetting(
    val needsLogin: Boolean = false,
) {
    LibraryFilterDownloaded,
    LibraryFilterUnread,
    LibraryFilterCompleted,
    LibraryFilterStarted,
    LibraryFilterBookmarked,
    LibrarySort,
    LibraryDisplayMode,
    ChapterListDefaults,
    ThemeMode,
    StartScreen,
    ReaderModes,
    ReaderModeDirection,
    ReaderModeImageScale,
    ReaderModeNavigation,
    ReaderTapInvert,
    ReaderBackground,
    ReaderImageSaveTarget,
    DiscordStatus,
    ServerProxy,
    ServerAuth,
    SourcesDisplayMode,
    MigrationSources,
    ServerSignIn(needsLogin = true),
    ThemeColors,
}

@Serializable
data class RevertedSetting(
    val setting: StoredSetting,
    val readerMode: String? = null,
)
