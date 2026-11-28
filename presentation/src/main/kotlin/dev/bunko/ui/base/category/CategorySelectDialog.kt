/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.bunko.domain.category.model.Category
import dev.bunko.i18n.MR
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.dialog.MultiChoiceList
import dev.bunko.uicore.resources.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

@Composable
fun CategorySelectDialog(
    state: DialogState,
    categories: ImmutableList<Category>,
    oldCategories: ImmutableList<Category>,
    onCreate: suspend (String) -> Category?,
    onPositiveClick: (List<Category>, List<Category>) -> Unit,
) {
    if (!state.isShowing) return
    var checked by remember { mutableStateOf(oldCategories.map { it.id }.toSet()) }
    var created by remember { mutableStateOf(emptyList<Category>()) }
    val shown = remember(categories, created) {
        categories + created.filter { new -> categories.none { it.id == new.id } }
    }
    AppDialog(
        state = state,
        title = stringResource(MR.strings.select_categories),
        confirm = DialogButton(stringResource(MR.strings.action_ok)) {
            onPositiveClick(shown.filter { it.id in checked }, oldCategories)
        },
        dismissText = stringResource(MR.strings.action_cancel),
    ) {
        MultiChoiceList(
            shown.map { it.id to it.name }.toImmutableList(),
            checked,
        ) { checked = if (it in checked) checked - it else checked + it }
        NewCategoryRow { name ->
            val category = shown.find { it.name.equals(name, ignoreCase = true) }
                ?: onCreate(name)?.also { created = created + it }
                ?: return@NewCategoryRow false
            checked = checked + category.id
            true
        }
    }
}

@Composable
private fun NewCategoryRow(onAdd: suspend (String) -> Boolean) {
    var editing by remember { mutableStateOf(false) }
    if (!editing) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { editing = true }
                .heightIn(min = 48.dp)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(MR.strings.categories_add),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        return
    }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val canAdd = name.isNotBlank() && !busy
    val add = {
        if (canAdd) {
            scope.launch {
                busy = true
                if (onAdd(name.trim())) {
                    name = ""
                    editing = false
                }
                busy = false
            }
        }
    }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        singleLine = true,
        enabled = !busy,
        placeholder = { Text(stringResource(MR.strings.categories_create)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }),
        trailingIcon = {
            IconButton(onClick = { add() }, enabled = canAdd) {
                Icon(Icons.Filled.Check, contentDescription = stringResource(MR.strings.action_create))
            }
        },
        modifier = DialogContentPadding.fillMaxWidth().padding(top = 4.dp).focusRequester(focus),
    )
}
