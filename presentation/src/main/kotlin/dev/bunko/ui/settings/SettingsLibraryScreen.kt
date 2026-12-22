/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.uicore.resources.rememberLabels
import dev.icerock.moko.resources.StringResource
import dev.bunko.ui.base.ListScreen
import dev.bunko.ui.base.toastFailure
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunko.domain.category.interactor.GetCategories
import dev.bunko.domain.category.interactor.withoutDefault
import dev.bunko.domain.category.model.Category
import dev.bunko.domain.download.service.DownloadPreferences
import dev.bunko.domain.library.service.LibraryPreferences.Companion.GRID_COLUMNS
import dev.bunko.domain.library.service.LibraryPreferences.Companion.GRID_SIZE
import dev.bunko.domain.library.model.DisplayMode
import dev.bunko.domain.library.service.LibraryPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.MultiSelectDialog
import dev.bunko.ui.base.prefs.PreferenceRow
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.categories.CategoriesScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.bunko.ui.viewModel
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Inject
import kotlin.math.roundToInt
import dev.bunko.ui.base.dialog.AppDialog
import dev.bunko.ui.base.dialog.DialogButton
import dev.bunko.ui.base.dialog.DialogContentPadding
import dev.bunko.ui.base.dialog.DialogState
import dev.bunko.ui.base.dialog.rememberDialogState
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import dev.bunko.ui.base.res
import dev.bunko.ui.base.screen.BaseScreen

class SettingsLibraryScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsLibraryViewModel() }
        val navigator = LocalNavigator.currentOrThrow
        SettingsLibraryScreenContent(
            display = vm.display,
            autoDelete = vm.autoDelete,
            categoryCount = vm.categories.collectAsStateWithLifecycle().value,
            allCategories = vm.allCategories.collectAsStateWithLifecycle().value,
            openCategoriesScreen = { navigator.push(CategoriesScreen()) },
        )
    }
}

data class LibraryDisplayPreferences(
    val displayMode: PreferenceMutableStateFlow<DisplayMode>,
    val displayModeChoices: ImmutableMap<DisplayMode, StringResource>,
    val gridColumns: PreferenceMutableStateFlow<Int>,
    val gridColumnsLandscape: PreferenceMutableStateFlow<Int>,
    val gridSize: PreferenceMutableStateFlow<Int>,
    val unreadBadge: PreferenceMutableStateFlow<Boolean>,
    val downloadBadge: PreferenceMutableStateFlow<Boolean>,
    val languageBadge: PreferenceMutableStateFlow<Boolean>,
    val localBadge: PreferenceMutableStateFlow<Boolean>,
    val showContinueReading: PreferenceMutableStateFlow<Boolean>,
)

data class AutoDeletePreferences(
    val afterReading: PreferenceMutableStateFlow<Int>,
    val afterMarkedRead: PreferenceMutableStateFlow<Boolean>,
    val bookmarked: PreferenceMutableStateFlow<Boolean>,
    val excludedCategories: PreferenceMutableStateFlow<Set<String>>,
)

@Inject
class SettingsLibraryViewModel(
    libraryPreferences: LibraryPreferences,
    downloadPreferences: DownloadPreferences,
    getCategories: GetCategories,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val display = LibraryDisplayPreferences(
        displayMode = libraryPreferences.displayMode().asStateFlow(),
        displayModeChoices = DisplayMode.entries.associateWith { it.res }.toImmutableMap(),
        gridColumns = libraryPreferences.gridColumns().asStateFlow(),
        gridColumnsLandscape = libraryPreferences.gridColumnsLandscape().asStateFlow(),
        gridSize = libraryPreferences.gridSize().asStateFlow(),
        unreadBadge = libraryPreferences.unreadBadge().asStateFlow(),
        downloadBadge = libraryPreferences.downloadBadge().asStateFlow(),
        languageBadge = libraryPreferences.languageBadge().asStateFlow(),
        localBadge = libraryPreferences.localBadge().asStateFlow(),
        showContinueReading = libraryPreferences.showContinueReading().asStateFlow(),
    )

    val allCategories = getCategories.asFlow()
        .map { it.toImmutableList() }
        .catch { toastFailure(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())
    val categories = allCategories
        .map { it.withoutDefault().size }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    val autoDelete = AutoDeletePreferences(
        afterReading = downloadPreferences.deleteAfterReading().asStateFlow(),
        afterMarkedRead = downloadPreferences.deleteAfterMarkedRead().asStateFlow(),
        bookmarked = downloadPreferences.deleteBookmarked().asStateFlow(),
        excludedCategories = downloadPreferences.deleteExcludedCategories().asStateFlow(),
    )
}

@Composable
fun SettingsLibraryScreenContent(
    display: LibraryDisplayPreferences,
    autoDelete: AutoDeletePreferences,
    categoryCount: Int,
    allCategories: ImmutableList<Category>,
    openCategoriesScreen: () -> Unit,
) {
    val deleteAfterReadingSlot by autoDelete.afterReading.collectAsStateWithLifecycle()
    val deleteOnMarkedRead by autoDelete.afterMarkedRead.collectAsStateWithLifecycle()
    val autoDeleteEnabled = deleteAfterReadingSlot > 0 || deleteOnMarkedRead
    ListScreen(stringResource(MR.strings.settings_library_screen)) {
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_display))
        }
        item {
            ChoicePreference(
                preference = display.displayMode,
                choices = rememberLabels(display.displayModeChoices),
                title = stringResource(MR.strings.display_mode),
            )
        }
        item {
            val displayModePref by display.displayMode.collectAsStateWithLifecycle()
            GridPreference(
                columnPreference = display.gridColumns,
                sizePreference = display.gridSize,
                title = stringResource(MR.strings.items_per_row_portrait),
                enabled = displayModePref != DisplayMode.List,
            )
        }
        item {
            val displayModePref by display.displayMode.collectAsStateWithLifecycle()
            GridPreference(
                columnPreference = display.gridColumnsLandscape,
                sizePreference = display.gridSize,
                title = stringResource(MR.strings.items_per_row_landscape),
                enabled = displayModePref != DisplayMode.List,
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_badges))
        }
        item {
            SwitchPreference(display.unreadBadge, stringResource(MR.strings.display_badge_unread))
        }
        item {
            SwitchPreference(display.downloadBadge, stringResource(MR.strings.display_badge_downloaded))
        }
        item {
            SwitchPreference(display.languageBadge, stringResource(MR.strings.display_badge_language))
        }
        item {
            SwitchPreference(display.localBadge, stringResource(MR.strings.display_badge_local))
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.other))
        }
        item {
            SwitchPreference(display.showContinueReading, stringResource(MR.strings.display_continue_reading))
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_organization))
        }
        item {
            PreferenceRow(
                stringResource(MR.strings.location_categories),
                onClick = { openCategoriesScreen() },
                subtitle = categoryCount.toString(),
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_downloads))
        }
        item {
            val choices = deleteAfterReadingChoices()
            ChoicePreference(
                preference = autoDelete.afterReading,
                choices = choices,
                title = stringResource(MR.strings.delete_after_reading),
                subtitle = stringResource(
                    MR.strings.delete_after_reading_sub,
                    choices[deleteAfterReadingSlot] ?: choices.getValue(0),
                ),
            )
        }
        item {
            SwitchPreference(
                preference = autoDelete.afterMarkedRead,
                title = stringResource(MR.strings.delete_after_marked_read),
                subtitle = stringResource(MR.strings.delete_after_marked_read_sub),
            )
        }
        item {
            SwitchPreference(
                preference = autoDelete.bookmarked,
                title = stringResource(MR.strings.delete_bookmarked),
                subtitle = stringResource(MR.strings.delete_bookmarked_sub),
                enabled = autoDeleteEnabled,
            )
        }
        item {
            ExcludedCategoriesPreference(
                preference = autoDelete.excludedCategories,
                categories = allCategories,
                enabled = autoDeleteEnabled,
            )
        }
    }
}

@Composable
private fun GridPreference(
    columnPreference: PreferenceMutableStateFlow<Int>,
    sizePreference: PreferenceMutableStateFlow<Int>,
    title: String,
    enabled: Boolean,
) {
    val columnPrefValue by columnPreference.collectAsStateWithLifecycle()
    val sizePrefValue by sizePreference.collectAsStateWithLifecycle()
    val dialogState = rememberDialogState()
    PreferenceRow(
        title = title,
        subtitle = if (columnPrefValue < 1) {
            stringResource(MR.strings.items_per_row_sub_adaptive, sizePrefValue)
        } else {
            stringResource(MR.strings.items_per_row_sub, columnPrefValue)
        },
        onClick = {
            dialogState.show()
        },
        enabled = enabled,
    )
    GridPrefDialog(
        state = dialogState,
        initialColumns = columnPrefValue,
        initialSize = sizePrefValue,
        title = title,
        onSelected = { columns, size ->
            columnPreference.value = columns
            sizePreference.value = size
        },
    )
}

@Composable
private fun GridPrefDialog(
    state: DialogState,
    initialColumns: Int,
    initialSize: Int,
    onCloseRequest: () -> Unit = {},
    onSelected: (columns: Int, size: Int) -> Unit,
    title: String,
) {
    var columns by remember(initialColumns, state.isShowing) { mutableFloatStateOf(initialColumns.toFloat()) }
    var size by remember(initialSize, state.isShowing) { mutableFloatStateOf(initialSize.toFloat()) }
    AppDialog(
        state = state,
        title = title,
        confirm = DialogButton(stringResource(MR.strings.action_ok)) {
            onSelected(GRID_COLUMNS.nearest(columns), GRID_SIZE.nearest(size))
        },
        dismissText = stringResource(MR.strings.action_cancel),
        onDismiss = onCloseRequest,
    ) {
        Column(DialogContentPadding) {
            val columnsInt = GRID_COLUMNS.nearest(columns)
            val adaptive = columnsInt < 1
            SliderLabel(
                stringResource(MR.strings.grid_columns),
                if (adaptive) stringResource(MR.strings.adaptive) else columnsInt.toString(),
            )
            Slider(
                value = columns,
                onValueChange = { columns = it },
                modifier = Modifier.fillMaxWidth(),
                valueRange = GRID_COLUMNS.sliderRange(),
                steps = GRID_COLUMNS.sliderSteps(),
            )
            AnimatedVisibility(adaptive) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    SliderLabel(stringResource(MR.strings.grid_size), GRID_SIZE.nearest(size).toString())
                    Slider(
                        value = size,
                        onValueChange = { size = it },
                        modifier = Modifier.fillMaxWidth(),
                        valueRange = GRID_SIZE.sliderRange(),
                        steps = GRID_SIZE.sliderSteps(),
                    )
                }
            }
        }
    }
}

@Composable
private fun deleteAfterReadingChoices(): ImmutableMap<Int, String> {
    val disabled = stringResource(MR.strings.disabled)
    val slots = listOf(
        stringResource(MR.strings.delete_after_reading_last),
        stringResource(MR.strings.delete_after_reading_second),
        stringResource(MR.strings.delete_after_reading_third),
        stringResource(MR.strings.delete_after_reading_fourth),
        stringResource(MR.strings.delete_after_reading_fifth),
    ).take(DownloadPreferences.DELETE_SLOTS)
    return remember(disabled, slots) {
        (listOf(0 to disabled) + slots.mapIndexed { index, label -> index + 1 to label }).toMap().toImmutableMap()
    }
}

@Composable
private fun ExcludedCategoriesPreference(
    preference: PreferenceMutableStateFlow<Set<String>>,
    categories: ImmutableList<Category>,
    enabled: Boolean,
) {
    val excluded by preference.collectAsStateWithLifecycle()
    val dialogState = rememberDialogState()
    val names = remember(excluded, categories) {
        categories.filter { it.id.toString() in excluded }.joinToString { it.name }
    }
    PreferenceRow(
        title = stringResource(MR.strings.delete_excluded_categories),
        subtitle = names.ifEmpty { stringResource(MR.strings.delete_excluded_categories_sub) },
        onClick = dialogState::show,
        enabled = enabled && categories.isNotEmpty(),
    )
    MultiSelectDialog(
        state = dialogState,
        items = remember(categories) { categories.map { it.id to it.name }.toImmutableList() },
        selected = remember(excluded, categories) {
            categories.map { it.id }.filter { it.toString() in excluded }.toImmutableList()
        },
        onFinished = { picked -> preference.value = picked.mapTo(HashSet()) { it.toString() } },
        title = stringResource(MR.strings.delete_excluded_categories),
    )
}

internal fun IntProgression.sliderRange(): ClosedFloatingPointRange<Float> = first.toFloat()..last.toFloat()

internal fun IntProgression.sliderSteps(): Int = (last - first) / step - 1

internal fun IntProgression.nearest(value: Float): Int =
    (first + ((value - first) / step).roundToInt() * step).coerceIn(first, last)

@Composable
private fun SliderLabel(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}
