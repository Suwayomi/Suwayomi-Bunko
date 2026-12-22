/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import dev.bunko.uicore.theme.BunkoMotion
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.bunko.i18n.MR
import dev.bunko.ui.util.compose.rememberLastKept
import dev.bunko.uicore.resources.stringResource

@Composable
fun AppStateBanners(
    offline: Boolean,
    onDeviceOnly: Boolean,
    incognito: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val topColor = when {
        offline -> colors.secondaryContainer
        onDeviceOnly -> colors.tertiaryContainer
        incognito -> colors.primaryContainer
        else -> null
    }
    val strip = animateColorAsState(
        rememberLastKept(topColor) { it != null } ?: Color.Transparent,
        tween(BunkoMotion.MEDIUM_MS),
        label = "status-strip",
    )
    Column(modifier) {
        AnimatedVisibility(visible = topColor != null, enter = BannerEnter, exit = BannerExit) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .drawBehind { drawRect(strip.value) },
            )
        }
        StateBanner(
            visible = offline,
            icon = Icons.Rounded.CloudOff,
            text = stringResource(MR.strings.offline_banner),
            containerColor = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
        )
        StateBanner(
            visible = onDeviceOnly && !offline,
            icon = Icons.Rounded.OfflinePin,
            text = stringResource(MR.strings.library_on_device_banner),
            containerColor = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer,
        )
        StateBanner(
            visible = incognito,
            icon = Icons.Rounded.VisibilityOff,
            text = stringResource(MR.strings.incognito_banner),
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        )
    }
}

private val BannerEnter = expandVertically(tween(BunkoMotion.LONG_MS, easing = BunkoMotion.EmphasizedDecelerate))
private val BannerExit = shrinkVertically(tween(BunkoMotion.MEDIUM_MS, easing = BunkoMotion.EmphasizedAccelerate))

@Composable
private fun StateBanner(
    visible: Boolean,
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = BannerEnter,
        exit = BannerExit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerColor)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}
