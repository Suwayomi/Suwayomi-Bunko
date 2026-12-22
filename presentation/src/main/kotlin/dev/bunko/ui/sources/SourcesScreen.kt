/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.sources

import dev.bunko.ui.base.screen.BaseScreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

class SourcesScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val browse = remember { BrowseScreen(BrowseTab.Sources) }
        LocalNavigator.currentOrThrow.saveableState("sourcesHome", browse) {
            browse.Content()
        }
    }
}
