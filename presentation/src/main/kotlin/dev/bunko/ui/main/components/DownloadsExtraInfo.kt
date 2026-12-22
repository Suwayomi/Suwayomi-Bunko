/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import dev.bunko.domain.base.ServiceStatus
import dev.bunko.domain.download.model.DownloaderState
import dev.bunko.i18n.MR
import dev.bunko.ui.rememberPresenter
import dev.bunko.uicore.resources.stringResource

@Composable
fun DownloadsExtraInfo() {
    val vm = rememberPresenter { downloadsInfoPresenter() }
    val serviceStatus by vm.serviceStatus.collectAsStateWithLifecycle()
    val downloaderStatus by vm.downloaderStatus.collectAsStateWithLifecycle()
    val list by vm.downloadQueue.collectAsStateWithLifecycle()
    val text = when (serviceStatus) {
        ServiceStatus.STARTING -> stringResource(MR.strings.downloads_loading)

        ServiceStatus.RUNNING -> {
            if (list.isNotEmpty()) {
                val remainingDownloads = stringResource(MR.strings.downloads_remaining, list.size)
                if (downloaderStatus == DownloaderState.STOPPED) {
                    stringResource(MR.strings.downloads_paused) + "  •  " + remainingDownloads
                } else {
                    remainingDownloads
                }
            } else {
                null
            }
        }

        ServiceStatus.STOPPED -> null
    }
    if (!text.isNullOrBlank()) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (serviceStatus == ServiceStatus.STOPPED) {
        Box(
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClick = vm::restartDownloader),
        ) {
            Text(
                stringResource(MR.strings.downloads_stopped),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
