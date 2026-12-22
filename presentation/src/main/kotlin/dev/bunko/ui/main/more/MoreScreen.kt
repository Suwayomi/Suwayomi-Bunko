/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.more

import dev.bunko.ui.base.screen.BaseScreen
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.ui.viewModel
import dev.bunko.ui.main.more.components.MoreContent

class MoreScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { moreViewModel() }
        MoreContent(
            incognito = vm.incognito.collectAsStateWithLifecycle().value,
            setIncognito = { vm.incognito.value = it },
        )
    }
}
