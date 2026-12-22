/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.migration

import androidx.compose.runtime.Immutable
import dev.bunko.core.prefs.Preference
import dev.bunko.domain.manga.interactor.MigrationOptions
import dev.bunko.domain.source.service.CatalogPreferences
import dev.bunko.i18n.MR
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.flow.MutableStateFlow

enum class MigrationOptionPref(
    val title: StringResource,
    val subtitle: StringResource? = null,
    val preference: (CatalogPreferences) -> Preference<Boolean>,
) {
    Chapters(MR.strings.migrate_option_chapters, preference = CatalogPreferences::migrateChapters),
    Categories(MR.strings.migrate_option_categories, preference = CatalogPreferences::migrateCategories),
    Tracking(MR.strings.migrate_option_tracking, preference = CatalogPreferences::migrateTracking),
    EntrySettings(MR.strings.migrate_option_entry_settings, preference = CatalogPreferences::migrateEntrySettings),
    DeleteDownloads(
        MR.strings.migrate_option_delete_downloads,
        MR.strings.migrate_option_migrate_only,
        CatalogPreferences::migrateDeleteDownloads,
    ),
    ;

    companion object {
        fun toOptions(isOn: (MigrationOptionPref) -> Boolean) =
            MigrationOptions(
                chapters = isOn(Chapters),
                categories = isOn(Categories),
                tracking = isOn(Tracking),
                entrySettings = isOn(EntrySettings),
                deleteDownloads = isOn(DeleteDownloads),
            )
    }
}

@Immutable
class MigrationOptionToggle(
    val option: MigrationOptionPref,
    val state: MutableStateFlow<Boolean>,
)

fun CatalogPreferences.migrationOptions(): MigrationOptions = MigrationOptionPref.toOptions { it.preference(this).get() }
