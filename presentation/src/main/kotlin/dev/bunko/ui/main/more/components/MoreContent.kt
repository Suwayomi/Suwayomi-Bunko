/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.main.more.components

import dev.bunko.ui.base.ListScreen
import dev.bunko.uicore.theme.BunkoMetrics
import dev.bunko.uicore.theme.BunkoShapes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import dev.bunko.i18n.MR
import dev.bunko.ui.main.MoreMenus
import dev.bunko.ui.settings.SettingsServerScreen
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.resources.toPainter
import cafe.adriel.voyager.navigator.LocalNavigator

@Composable
fun MoreContent(
    incognito: Boolean,
    setIncognito: (Boolean) -> Unit,
) {
    ListScreen(stringResource(MR.strings.location_more)) {
        item {
            val navigator = LocalNavigator.current
            MoreHeaderCard(onClick = { navigator?.push(SettingsServerScreen()) })
        }
        item {
            MoreGroup {
                IncognitoItem(incognito, setIncognito)
            }
        }
        MoreMenus.groups.forEach { menus ->
            item { MoreMenuGroup(menus) }
        }
    }
}

@Composable
private fun MoreMenuGroup(menus: List<MoreMenus>) {
    val navigator = LocalNavigator.current
    MoreGroup {
        menus.fastForEach { menu ->
            MoreItem(
                menu = menu,
                onClick = { navigator?.push(menu.route.create()) },
            )
        }
    }
}

@Composable
private fun MoreHeaderCard(onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        shape = BunkoShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.clickable(onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = MR.images.icon.toPainter(),
                contentDescription = null,
                modifier = Modifier.size(56.dp).clip(BunkoShapes.Control),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(MR.strings.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(MR.strings.more_server_shortcut),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IncognitoItem(
    incognito: Boolean,
    setIncognito: (Boolean) -> Unit,
) {
    MoreRow(
        icon = Icons.Rounded.VisibilityOff,
        title = stringResource(MR.strings.incognito_mode),
        description = stringResource(MR.strings.incognito_mode_desc),
        onClick = { setIncognito(!incognito) },
        trailing = { Switch(incognito, onCheckedChange = setIncognito) },
    )
}

@Composable
private fun MoreGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = BunkoShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun MoreItem(
    menu: MoreMenus,
    onClick: () -> Unit,
) {
    MoreRow(
        icon = menu.icon,
        title = stringResource(menu.textKey),
        description = stringResource(menu.descriptionKey),
        onClick = onClick,
        extra = menu.extraInfo,
    )
}

@Composable
private fun MoreRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = BunkoMetrics.RowGutter, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(BunkoMetrics.RowIconGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            extra?.invoke()
        }
        trailing?.invoke()
    }
}
