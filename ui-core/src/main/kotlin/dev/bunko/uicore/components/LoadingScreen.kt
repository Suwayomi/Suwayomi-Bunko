/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.bunko.i18n.MR
import dev.bunko.uicore.resources.stringResource

@Composable
fun LoadingScreen(
    isLoading: Boolean = true,
    modifier: Modifier = Modifier.fillMaxSize(),
    errorMessage: String? = null,
    errorDetail: String? = null,
    retryMessage: String = stringResource(MR.strings.action_retry),
    retry: (() -> Unit)? = null,
) {
    Crossfade(isLoading, modifier) {
        Box(Modifier.fillMaxSize()) {
            if (it) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                ErrorScreen(errorMessage, errorDetail = errorDetail, retryMessage = retryMessage, retry = retry)
            }
        }
    }
}
