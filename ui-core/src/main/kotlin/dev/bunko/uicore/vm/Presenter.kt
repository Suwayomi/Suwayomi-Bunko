/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.vm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

abstract class Presenter(
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    final override val scope: CoroutineScope = MainScope()

    override fun onDispose() {
        scope.cancel()
    }
}
