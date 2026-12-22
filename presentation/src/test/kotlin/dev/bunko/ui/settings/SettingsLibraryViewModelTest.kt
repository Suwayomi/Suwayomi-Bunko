/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.domain.ServerListeners
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.category.service.CategoryRepository
import dev.bunko.domain.download.service.DownloadPreferences
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.ui.unused
import dev.bunko.uicore.vm.ContextWrapper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class SettingsLibraryViewModelTest {
    private fun viewModel(vararg categories: Category): SettingsLibraryViewModel {
        val context = RuntimeEnvironment.getApplication()
        val preferences = PreferenceStoreFactory(context)
        val repository = object : CategoryRepository by unused() {
            override fun getCategories(cacheFirst: Boolean) = flowOf(categories.toList())
        }
        return SettingsLibraryViewModel(
            LibraryPreferences(preferences.create("library")),
            DownloadPreferences(preferences.create("download")),
            GetCategories(repository, ServerListeners()),
            ContextWrapper(context),
        )
    }

    @Test
    fun `the count leaves out the built-in category only`() =
        runTest {
            val viewModel = viewModel(
                Category(Category.DEFAULT_ID, 0, "Default", default = true),
                Category(4, 1, "Reading", default = true),
                Category(5, 2, "Finished", default = false),
            )

            assertEquals(2, viewModel.categories.first { it > 0 })
        }
}
