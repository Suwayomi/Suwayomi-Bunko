/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.about

import dev.bunko.ui.base.screen.BaseScreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalUriHandler
import dev.bunko.ui.main.about.components.AboutContent
import dev.bunko.ui.main.about.licenses.LicensesScreen
import dev.bunko.ui.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch

class AboutScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { aboutViewModel() }
        val uriHandler = LocalUriHandler.current
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(vm) {
            launch {
                vm.updates.collect {
                    uriHandler.openUri(it.release.releaseLink)
                }
            }
        }
        AboutContent(
            about = vm.serverAbout.collectAsStateWithLifecycle().value,
            retryAbout = vm::retryAbout,
            formattedBuildTime = vm.formattedBuildTime.collectAsStateWithLifecycle().value,
            checkForUpdates = vm::checkForUpdates,
            openSourceLicenses = {
                navigator push LicensesScreen()
            },
        )
    }
}
