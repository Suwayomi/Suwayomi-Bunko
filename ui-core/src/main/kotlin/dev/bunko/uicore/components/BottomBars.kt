/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

val LocalBottomNavHeight = compositionLocalOf { 0.dp }

val WindowInsets.Companion.bottomNav
    @Composable get() = WindowInsets(bottom = LocalBottomNavHeight.current)

val WindowInsets.Companion.bottomBars
    @Composable get() = bottomNav.add(navigationBars.only(WindowInsetsSides.Bottom))
