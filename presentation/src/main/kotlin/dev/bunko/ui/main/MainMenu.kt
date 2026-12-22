/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main

import dev.bunko.ui.main.components.RevertedSettingsDialog
import dev.bunko.ui.main.components.AppStateBanners
import dev.bunko.ui.main.components.SyncStatusChip
import dev.bunko.ui.reader.SyncStatus
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.bunko.ui.base.LocalDateFormat
import dev.bunko.ui.rememberPresenter
import androidx.activity.compose.BackHandler
import dev.bunko.ui.main.components.WithBottomNav
import cafe.adriel.voyager.navigator.Navigator
import dev.bunko.ui.base.navigation.BunkoScreenTransition
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration.Companion.seconds

@Composable
fun MainMenu() {
    val vm = rememberPresenter { mainPresenter() }
    val confirmExit by vm.confirmExit.collectAsStateWithLifecycle()
    val revertedSettings by vm.revertedSettings.collectAsStateWithLifecycle()
    if (revertedSettings.isNotEmpty()) {
        RevertedSettingsDialog(revertedSettings, vm::dismissRevertedSettings)
    }
    val dateFormat by vm.dateFormat.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalDateFormat provides dateFormat) {
        Surface {
            Navigator(vm.startScreen.route.create()) { navigator ->
                WithBottomNav(navigator) {
                    MainWindow(navigator, vm.syncStatus, vm.offline, vm.onDeviceOnly, vm.incognito, Modifier)
                }
                BackHandler(navigator.size == 1 && navigator.lastItem::class != vm.startScreen.route.screen) {
                    navigator replaceAll vm.startScreen.route.create()
                }
                var exitConfirmed by remember { mutableStateOf(false) }
                LaunchedEffect(exitConfirmed) {
                    delay(2.seconds)
                    exitConfirmed = false
                }
                BackHandler(
                    confirmExit &&
                        navigator.size == 1 &&
                        navigator.lastItem::class == vm.startScreen.route.screen &&
                        !exitConfirmed,
                ) {
                    exitConfirmed = true
                    vm.confirmExitToast()
                }
            }
        }
    }
}

@Composable
fun MainWindow(
    navigator: Navigator,
    syncStatus: StateFlow<SyncStatus>,
    offline: StateFlow<Boolean>,
    onDeviceOnly: StateFlow<Boolean>,
    incognito: StateFlow<Boolean>,
    modifier: Modifier,
) {
    val bannerInsets = remember { BannerInsets() }
    Surface(Modifier.fillMaxSize() then modifier) {
        Layout(
            content = {
                Banners(offline, onDeviceOnly, incognito)
                Box(Modifier.consumeWindowInsets(bannerInsets)) {
                    BunkoScreenTransition(navigator)
                    SyncChip(syncStatus, Modifier.align(Alignment.BottomCenter))
                }
            },
        ) { (banners, content), constraints ->
            val loose = constraints.copy(minHeight = 0)
            val bannersPlaceable = banners.measure(loose)
            bannerInsets.top = bannersPlaceable.height
            val contentHeight = (constraints.maxHeight - bannersPlaceable.height).coerceAtLeast(0)
            val contentPlaceable = content.measure(loose.copy(minHeight = contentHeight, maxHeight = contentHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                contentPlaceable.place(0, bannersPlaceable.height)
                bannersPlaceable.place(0, 0)
            }
        }
    }
}

@Composable
private fun Banners(
    offline: StateFlow<Boolean>,
    onDeviceOnly: StateFlow<Boolean>,
    incognito: StateFlow<Boolean>,
) = AppStateBanners(
    offline = offline.collectAsStateWithLifecycle().value,
    onDeviceOnly = onDeviceOnly.collectAsStateWithLifecycle().value,
    incognito = incognito.collectAsStateWithLifecycle().value,
)

@Composable
private fun SyncChip(
    status: StateFlow<SyncStatus>,
    modifier: Modifier,
) = SyncStatusChip(status.collectAsStateWithLifecycle().value, modifier)

private class BannerInsets : WindowInsets {
    var top by mutableIntStateOf(0)

    override fun getLeft(
        density: Density,
        layoutDirection: LayoutDirection,
    ) = 0

    override fun getTop(density: Density) = top

    override fun getRight(
        density: Density,
        layoutDirection: LayoutDirection,
    ) = 0

    override fun getBottom(density: Density) = 0
}
