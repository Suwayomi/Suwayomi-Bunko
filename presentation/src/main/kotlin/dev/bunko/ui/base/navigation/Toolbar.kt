/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import dev.bunko.i18n.MR
import dev.bunko.uicore.components.keyboardHandler
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.theme.Contrast
import dev.bunko.uicore.theme.color
import dev.bunko.uicore.theme.lab
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
fun Toolbar(
    name: String,
    navigator: Navigator? = LocalNavigator.current,
    closable: Boolean = (navigator?.size ?: 0) > 1,
    onClose: () -> Unit = { navigator?.pop() },
    closeIcon: ImageVector? = null,
    modifier: Modifier = Modifier,
    actions: @Composable () -> ImmutableList<Action> = { remember { persistentListOf() } },
    searchText: String? = null,
    search: ((String) -> Unit)? = null,
    searchSubmit: (() -> Unit)? = null,
    closeSearchOnBack: Boolean = true,
    isActionMode: Boolean = false,
    containerColor: Color? = null,
    fadeIn: (() -> Float)? = null,
) {
    var searchMode by rememberSaveable { mutableStateOf(!searchText.isNullOrEmpty()) }

    fun closeSearch() {
        search?.invoke("")
        searchSubmit?.invoke()
        searchMode = false
    }
    BackHandler(searchMode && closeSearchOnBack, ::closeSearch)

    val container = containerColor ?: if (isActionMode) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surface
    }
    val opaque by remember(fadeIn) { derivedStateOf { fadeIn == null || fadeIn() > 0.5f } }
    TopAppBar(
        modifier = if (fadeIn == null) modifier else modifier.drawBehind { drawRect(container, alpha = fadeIn()) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (fadeIn == null) container else Color.Transparent,
            titleContentColor = if (isActionMode) {
                MaterialTheme.colorScheme.onSurface
            } else {
                toolbarTitleColor(if (opaque) container else MaterialTheme.colorScheme.surface)
            },
        ),
        title = {
            if (searchMode) {
                SearchField(searchText.orEmpty(), search ?: {}, searchSubmit)
            } else {
                Text(
                    name,
                    style = toolbarTitleStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (fadeIn == null) Modifier else Modifier.graphicsLayer { alpha = fadeIn() },
                )
            }
        },
        navigationIcon = {
            if (closable || searchMode) {
                IconButton(onClick = { if (searchMode && closeSearchOnBack) closeSearch() else onClose() }) {
                    Icon(
                        closeIcon ?: Icons.AutoMirrored.Rounded.ArrowBack,
                        stringResource(MR.strings.action_close),
                    )
                }
            }
        },
        actions = {
            if (search != null) {
                if (!searchMode) {
                    IconButton(onClick = { searchMode = true }) {
                        Icon(Icons.Rounded.Search, stringResource(MR.strings.action_search))
                    }
                } else if (!searchText.isNullOrEmpty()) {
                    IconButton(onClick = { search("") }) {
                        Icon(Icons.Rounded.Close, stringResource(MR.strings.action_close))
                    }
                }
            }
            ActionMenu(
                actions(),
                if (searchMode) 1 else 3,
            ) { onClick: () -> Unit, name: String, icon: ImageVector, enabled: Boolean ->
                IconButton(onClick = onClick, enabled = enabled) {
                    Icon(icon, name)
                }
            }
        },
    )
}

@Composable
fun toolbarTitleStyle(): TextStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)

@Composable
fun toolbarTitleColor(backdrop: Color = MaterialTheme.colorScheme.surface): Color {
    val colors = MaterialTheme.colorScheme
    return remember(backdrop, colors.onSurface, colors.surface) {
        Contrast.ink(backdrop.lab(), listOf(colors.onSurface.lab(), colors.surface.lab())).color()
    }
}

@Composable
private fun SearchField(
    text: String,
    onChange: (String) -> Unit,
    onSubmit: (() -> Unit)?,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (text.isEmpty()) runCatching { focusRequester.requestFocus() } }
    BasicTextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth()
            .focusRequester(focusRequester)
            .keyboardHandler(singleLine = true) {
                onSubmit?.invoke()
                it.clearFocus()
            },
        textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardActions = KeyboardActions {
            onSubmit?.invoke()
            focusManager.clearFocus()
        },
        maxLines = 1,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { innerTextField ->
            if (text.isEmpty()) {
                Text(
                    stringResource(MR.strings.action_searching),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            innerTextField()
        },
    )
}
