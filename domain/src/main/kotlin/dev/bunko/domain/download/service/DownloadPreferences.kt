/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.download.service

import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.PreferenceStore

class DownloadPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun deleteAfterReading(): Preference<Int> = preferenceStore.getInt("delete_after_reading", 0)

    fun deleteAfterMarkedRead(): Preference<Boolean> = preferenceStore.getBoolean("delete_after_marked_read", false)

    fun deleteBookmarked(): Preference<Boolean> = preferenceStore.getBoolean("delete_bookmarked", false)

    fun deleteExcludedCategories(): Preference<Set<String>> = preferenceStore.getStringSet("delete_excluded_categories", emptySet())

    companion object {
        const val DELETE_SLOTS = 5
    }
}
