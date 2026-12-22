/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import dev.bunko.domain.discord.model.DiscordStatus
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.manga.model.MangaStatus
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.StringResource

val Sort.res: StringResource
    get() = when (this) {
        Sort.ALPHABETICAL -> MR.strings.sort_alphabetical
        Sort.UNREAD -> MR.strings.sort_unread
        Sort.DATE_ADDED -> MR.strings.sort_date_added
        Sort.LAST_READ -> MR.strings.sort_last_read
        Sort.LATEST_CHAPTER -> MR.strings.sort_latest_chapter
        Sort.LATEST_FETCHED -> MR.strings.sort_latest_fetched
        Sort.LAST_UPDATE_CHECK -> MR.strings.sort_last_update_check
        Sort.TOTAL_CHAPTERS -> MR.strings.sort_total_chapters
        Sort.DOWNLOADED -> MR.strings.sort_downloaded
    }

val DisplayMode.res: StringResource
    get() = when (this) {
        DisplayMode.CompactGrid -> MR.strings.display_compact
        DisplayMode.ComfortableGrid -> MR.strings.display_comfortable
        DisplayMode.CoverOnlyGrid -> MR.strings.display_cover_only
        DisplayMode.List -> MR.strings.display_list
    }

val MangaStatus.res: StringResource
    get() = when (this) {
        MangaStatus.UNKNOWN -> MR.strings.status_unknown
        MangaStatus.ONGOING -> MR.strings.status_ongoing
        MangaStatus.COMPLETED -> MR.strings.status_completed
        MangaStatus.LICENSED -> MR.strings.status_licensed
        MangaStatus.PUBLISHING_FINISHED -> MR.strings.status_publishing_finished
        MangaStatus.CANCELLED -> MR.strings.status_cancelled
        MangaStatus.ON_HIATUS -> MR.strings.status_on_hiatus
    }

val Direction.res: StringResource
    get() = when (this) {
        Direction.Down -> MR.strings.dir_down
        Direction.Left -> MR.strings.dir_rtl
        Direction.Right -> MR.strings.dir_ltr
        Direction.Up -> MR.strings.dir_up
    }

val ImageScale.res: StringResource
    get() = when (this) {
        ImageScale.FitScreen -> MR.strings.scale_fit_screen
        ImageScale.Stretch -> MR.strings.scale_stretch
        ImageScale.FitWidth -> MR.strings.scale_fit_width
        ImageScale.FitHeight -> MR.strings.scale_fit_height
        ImageScale.OriginalSize -> MR.strings.scale_original
        ImageScale.SmartFit -> MR.strings.scale_smart
    }

val NavigationMode.res: StringResource
    get() = when (this) {
        NavigationMode.Disabled -> MR.strings.disabled
        NavigationMode.LNavigation -> MR.strings.nav_l_shaped
        NavigationMode.KindlishNavigation -> MR.strings.nav_kindle_ish
        NavigationMode.EdgeNavigation -> MR.strings.nav_edge
        NavigationMode.RightAndLeftNavigation -> MR.strings.nav_left_right
    }

val ReaderBackground.res: StringResource
    get() = when (this) {
        ReaderBackground.Black -> MR.strings.reader_background_black
        ReaderBackground.Gray -> MR.strings.reader_background_gray
        ReaderBackground.White -> MR.strings.reader_background_white
        ReaderBackground.System -> MR.strings.reader_background_system
    }

val DiscordStatus.res: StringResource
    get() = when (this) {
        DiscordStatus.Online -> MR.strings.discord_status_online
        DiscordStatus.Idle -> MR.strings.discord_status_idle
        DiscordStatus.Dnd -> MR.strings.discord_status_dnd
    }
