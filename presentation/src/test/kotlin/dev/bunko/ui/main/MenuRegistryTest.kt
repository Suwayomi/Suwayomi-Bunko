/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main

import dev.bunko.domain.ui.model.StartScreen
import kotlin.test.Test
import kotlin.test.assertEquals

class MenuRegistryTest {
    private fun assertMakesItsScreen(route: Route) = assertEquals(route.screen, route.create()::class)

    @Test
    fun everyRouteMakesTheScreenItNames() {
        TopLevelMenus.entries.forEach { assertMakesItsScreen(it.route) }
        MoreMenus.entries.forEach { assertMakesItsScreen(it.route) }
        StartScreen.entries.forEach { assertMakesItsScreen(it.route) }
    }

    @Test
    fun theMoreScreenKeepsItsCards() {
        assertEquals(
            listOf(
                listOf(MoreMenus.Downloads, MoreMenus.Offline, MoreMenus.Statistics),
                listOf(
                    MoreMenus.General,
                    MoreMenus.Appearance,
                    MoreMenus.Reader,
                    MoreMenus.LibrarySettings,
                    MoreMenus.Tracking,
                    MoreMenus.Categories,
                    MoreMenus.Backup,
                    MoreMenus.Sync,
                    MoreMenus.Advanced,
                ),
                listOf(MoreMenus.About),
            ),
            MoreMenus.groups,
        )
    }

    @Test
    fun startScreensOpenTheirTabs() {
        assertEquals(TopLevelMenus.Browse.route, StartScreen.Sources.route)
        assertEquals(TopLevelMenus.Library.route, StartScreen.Library.route)
    }
}
