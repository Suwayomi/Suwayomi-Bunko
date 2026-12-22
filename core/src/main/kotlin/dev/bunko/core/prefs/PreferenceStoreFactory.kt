/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.core.prefs

import android.content.Context
import com.russhwolf.settings.Settings
import dev.bunko.core.di.AppScope
import me.tatarka.inject.annotations.Inject
import java.util.concurrent.ConcurrentHashMap

@AppScope
@Inject
class PreferenceStoreFactory(
    private val context: Context,
) {
    private val stores = ConcurrentHashMap<String, StandardPreferenceStore>()

    private fun store(name: String): StandardPreferenceStore =
        stores.getOrPut(name) {
            StandardPreferenceStore(context.getSharedPreferences(name, Context.MODE_PRIVATE))
        }

    fun create(vararg names: String): PreferenceStore = store(names.joinToString(separator = "_"))

    fun settings(vararg names: String): Settings = store(names.joinToString(separator = "_")).settings
}
