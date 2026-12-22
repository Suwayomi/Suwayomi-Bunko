/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bunko.i18n.MR
import dev.bunko.uicore.resources.stringResource
import kotlin.random.Random

@Composable
fun ErrorScreen(
    errorMessage: String? = null,
    modifier: Modifier = Modifier,
    errorDetail: String? = null,
    retryMessage: String = stringResource(MR.strings.action_retry),
    retry: (() -> Unit)? = null,
) {
    val errorFace = remember { getRandomErrorFace() }
    CenteredMessage(spacing = 8.dp, modifier) {
        Text(
            errorFace,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (errorMessage != null) {
            Text(
                errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        if (errorDetail != null) {
            Text(
                errorDetail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (retry != null) {
            TextButton(retry) { Text(retryMessage) }
        }
    }
}

private val ERROR_FACES = arrayOf(
    "(･o･;)",
    "Σ(ಠ_ಠ)",
    "ಥ_ಥ",
    "(˘･_･˘)",
    "(；￣Д￣)",
    "(･Д･。",
)

fun getRandomErrorFace(): String = ERROR_FACES[Random.nextInt(ERROR_FACES.size)]
