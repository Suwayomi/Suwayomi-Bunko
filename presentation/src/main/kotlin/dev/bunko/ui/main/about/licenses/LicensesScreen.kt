/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.about.licenses

import dev.bunko.ui.base.screen.BaseScreen
import androidx.compose.runtime.Composable
import dev.bunko.ui.main.about.licenses.components.LicensesContent

class LicensesScreen : BaseScreen() {
    @Composable
    override fun Content() {
        LicensesContent()
    }
}
