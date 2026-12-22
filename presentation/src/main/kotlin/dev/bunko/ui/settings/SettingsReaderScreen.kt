/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.ListScreen
import dev.bunko.uicore.theme.BunkoShapes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.util.fastForEach
import dev.bunko.domain.reader.model.Direction
import dev.bunko.domain.reader.model.ImageSaveTarget
import dev.bunko.domain.reader.model.ImageScale
import dev.bunko.domain.reader.model.NavigationMode
import dev.bunko.domain.reader.model.ReaderBackground
import dev.bunko.domain.reader.model.TappingInvertMode
import dev.bunko.domain.reader.service.ReaderModePreferences
import dev.bunko.domain.reader.service.ReaderPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.prefs.ChoicePreference
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.reader.readerModeLabel
import dev.bunko.ui.viewModel
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.uicore.prefs.asStateIn
import dev.bunko.ui.reader.rememberReaderModeLabels
import dev.bunko.uicore.resources.rememberLabels
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.plus
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import me.tatarka.inject.annotations.Inject
import dev.bunko.ui.base.res

class SettingsReaderScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { settingsReaderViewModel() }
        SettingsReaderScreenContent(
            modes = rememberReaderModeLabels(vm.modes.collectAsStateWithLifecycle().value),
            selectedMode = vm.selectedMode,
            modeSettings = vm.modeSettings.collectAsStateWithLifecycle().value,
            directionChoices = vm.directionChoices,
            paddingChoices = vm.paddingChoices,
            getMaxSizeChoices = vm::maxSizeChoices,
            imageScaleChoices = vm.imageScaleChoices,
            navigationModeChoices = vm.navigationModeChoices,
            general = vm.general,
        )
    }
}

data class ReaderGeneralPreferences(
    val background: PreferenceMutableStateFlow<ReaderBackground>,
    val backgroundChoices: ImmutableMap<ReaderBackground, StringResource>,
    val keepScreenOn: PreferenceMutableStateFlow<Boolean>,
    val showPageNumber: PreferenceMutableStateFlow<Boolean>,
    val volumeKeys: PreferenceMutableStateFlow<Boolean>,
    val volumeKeysInverted: PreferenceMutableStateFlow<Boolean>,
    val tappingInvertMode: PreferenceMutableStateFlow<TappingInvertMode>,
    val tappingInvertChoices: ImmutableMap<TappingInvertMode, StringResource>,
    val imageSaveTarget: PreferenceMutableStateFlow<ImageSaveTarget>,
    val imageSaveTargetChoices: ImmutableMap<ImageSaveTarget, StringResource>,
    val imageSaveFolder: PreferenceMutableStateFlow<String>,
)

@Inject
class SettingsReaderViewModel(
    readerPreferences: ReaderPreferences,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val modes = readerPreferences.modes().asStateFlow()
        .map { it.toImmutableList() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())
    val selectedMode = readerPreferences.mode().asStateIn(scope)

    val general = ReaderGeneralPreferences(
        background = readerPreferences.background().asStateIn(scope),
        backgroundChoices = mapOf(
            ReaderBackground.Black to MR.strings.reader_background_black,
            ReaderBackground.Gray to MR.strings.reader_background_gray,
            ReaderBackground.White to MR.strings.reader_background_white,
            ReaderBackground.System to MR.strings.reader_background_system,
        ).toImmutableMap(),
        keepScreenOn = readerPreferences.keepScreenOn().asStateIn(scope),
        showPageNumber = readerPreferences.showPageNumber().asStateIn(scope),
        volumeKeys = readerPreferences.volumeKeys().asStateIn(scope),
        volumeKeysInverted = readerPreferences.volumeKeysInverted().asStateIn(scope),
        tappingInvertMode = readerPreferences.tappingInvertMode().asStateIn(scope),
        tappingInvertChoices = mapOf(
            TappingInvertMode.NONE to MR.strings.tap_invert_none,
            TappingInvertMode.HORIZONTAL to MR.strings.tap_invert_horizontal,
            TappingInvertMode.VERTICAL to MR.strings.tap_invert_vertical,
            TappingInvertMode.BOTH to MR.strings.tap_invert_both,
        ).toImmutableMap(),
        imageSaveTarget = readerPreferences.imageSaveTarget().asStateIn(scope),
        imageSaveTargetChoices = mapOf(
            ImageSaveTarget.Ask to MR.strings.image_save_target_ask,
            ImageSaveTarget.Phone to MR.strings.image_save_target_phone,
            ImageSaveTarget.Server to MR.strings.image_save_target_server,
        ).toImmutableMap(),
        imageSaveFolder = readerPreferences.imageSaveFolder().asStateIn(scope),
    )

    private val _modeSettings = MutableStateFlow<ImmutableList<ReaderModePreference>>(
        persistentListOf(),
    )
    val modeSettings = _modeSettings.asStateFlow()

    init {
        modes.onEach { modes ->
            val modeSettings = _modeSettings.value
            val modesInSettings = modeSettings.map { it.mode }
            _modeSettings.value =
                modeSettings.filter { it.mode in modes }.toPersistentList() + modes.filter {
                    it !in modesInSettings
                }.map {
                    ReaderModePreference(scope, it, readerPreferences.getMode(it))
                }
        }.launchIn(scope)
    }

    val directionChoices = Direction.entries.associateWith { it.res }.toImmutableMap()

    val paddingChoices = persistentListOf(0, 8, 16, 32)

    private val acrossMaxSizes = persistentListOf(0, 700, 900, 1100)

    private val downMaxSizes = persistentListOf(0, 500, 700, 900)

    fun maxSizeChoices(direction: Direction) =
        if (direction == Direction.Right || direction == Direction.Left) acrossMaxSizes else downMaxSizes

    val imageScaleChoices = ImageScale.entries.associateWith { it.res }.toImmutableMap()

    val navigationModeChoices = NavigationMode.entries.associateWith { it.res }.toImmutableMap()
}

@Composable
private fun rememberDpLabels(
    sizes: ImmutableList<Int>,
    zero: StringResource,
): ImmutableMap<Int, String> {
    val zeroLabel = stringResource(zero)
    return remember(sizes, zeroLabel) { sizes.associateWith { if (it == 0) zeroLabel else "$it dp" }.toImmutableMap() }
}

class ReaderModePreference(
    val mode: String,
    val defaultMode: Boolean,
    val continuous: PreferenceMutableStateFlow<Boolean>,
    val direction: PreferenceMutableStateFlow<Direction>,
    val padding: PreferenceMutableStateFlow<Int>,
    val imageScale: PreferenceMutableStateFlow<ImageScale>,
    val fitSize: PreferenceMutableStateFlow<Boolean>,
    val maxSize: PreferenceMutableStateFlow<Int>,
    val navigationMode: PreferenceMutableStateFlow<NavigationMode>,
) {
    constructor(scope: CoroutineScope, mode: String, readerPreferences: ReaderModePreferences) :
        this(
            mode,
            readerPreferences.default().get(),
            readerPreferences.continuous().asStateIn(scope),
            readerPreferences.direction().asStateIn(scope),
            readerPreferences.padding().asStateIn(scope),
            readerPreferences.imageScale().asStateIn(scope),
            readerPreferences.fitSize().asStateIn(scope),
            readerPreferences.maxSize().asStateIn(scope),
            readerPreferences.navigationMode().asStateIn(scope),
        )
}

@Composable
fun SettingsReaderScreenContent(
    modes: ImmutableMap<String, String>,
    selectedMode: PreferenceMutableStateFlow<String>,
    modeSettings: ImmutableList<ReaderModePreference>,
    directionChoices: ImmutableMap<Direction, StringResource>,
    paddingChoices: ImmutableList<Int>,
    getMaxSizeChoices: (Direction) -> ImmutableList<Int>,
    imageScaleChoices: ImmutableMap<ImageScale, StringResource>,
    navigationModeChoices: ImmutableMap<NavigationMode, StringResource>,
    general: ReaderGeneralPreferences,
) {
    ListScreen(stringResource(MR.strings.settings_reader_screen)) {
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_display))
        }
        item {
            ChoicePreference(general.background, rememberLabels(general.backgroundChoices), stringResource(MR.strings.reader_background))
        }
        item {
            SwitchPreference(
                general.keepScreenOn,
                stringResource(MR.strings.reader_keep_screen_on),
            )
        }
        item {
            SwitchPreference(
                general.showPageNumber,
                stringResource(MR.strings.reader_show_page_number),
                stringResource(MR.strings.reader_show_page_number_sub),
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_navigation))
        }
        item {
            SwitchPreference(general.volumeKeys, stringResource(MR.strings.reader_volume_keys))
        }
        item {
            val volumeKeys by general.volumeKeys.collectAsStateWithLifecycle()
            SwitchPreference(
                general.volumeKeysInverted,
                stringResource(MR.strings.reader_volume_keys_inverted),
                enabled = volumeKeys,
            )
        }
        item {
            ChoicePreference(
                general.tappingInvertMode,
                rememberLabels(general.tappingInvertChoices),
                stringResource(MR.strings.reader_tap_invert),
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_saved_images))
        }
        item {
            ChoicePreference(general.imageSaveTarget, rememberLabels(general.imageSaveTargetChoices), stringResource(MR.strings.image_save_target))
        }
        item {
            ImageSaveFolderPreference(general.imageSaveFolder)
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_default_mode))
        }
        item {
            ChoicePreference(
                selectedMode,
                modes,
                stringResource(MR.strings.reader_mode),
            )
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.settings_section_mode_options))
        }
        modeSettings.fastForEach {
            item {
                ModeOptionsCard(readerModeLabel(it.mode)) {
                    ChoicePreference(
                        it.direction,
                        rememberLabels(directionChoices),
                        stringResource(MR.strings.direction),
                        enabled = !it.defaultMode,
                    )
                    SwitchPreference(
                        it.continuous,
                        stringResource(MR.strings.continuous),
                        stringResource(MR.strings.continuous_sub),
                        enabled = !it.defaultMode,
                    )
                    val continuous by it.continuous.collectAsStateWithLifecycle()
                    if (continuous) {
                        ChoicePreference(
                            it.padding,
                            rememberDpLabels(paddingChoices, MR.strings.page_padding_none),
                            stringResource(MR.strings.page_padding),
                        )
                        val direction by it.direction.collectAsStateWithLifecycle()
                        val (title, subtitle) = if (direction.isVertical) {
                            stringResource(MR.strings.force_fit_width) to stringResource(MR.strings.force_fit_width_sub)
                        } else {
                            stringResource(MR.strings.force_fit_height) to stringResource(MR.strings.force_fit_height_sub)
                        }
                        SwitchPreference(
                            it.fitSize,
                            title,
                            subtitle,
                        )
                        val maxSize by it.maxSize.collectAsStateWithLifecycle()
                        val (maxSizeTitle, maxSizeSubtitle) = if (direction.isVertical) {
                            stringResource(MR.strings.max_width) to stringResource(
                                MR.strings.max_width_sub,
                                maxSize,
                            )
                        } else {
                            stringResource(MR.strings.max_height) to stringResource(
                                MR.strings.max_height_sub,
                                maxSize,
                            )
                        }
                        ChoicePreference(
                            it.maxSize,
                            rememberDpLabels(getMaxSizeChoices(direction), MR.strings.max_size_unrestricted),
                            maxSizeTitle,
                            maxSizeSubtitle,
                        )
                    } else {
                        ChoicePreference(
                            it.imageScale,
                            rememberLabels(imageScaleChoices),
                            stringResource(MR.strings.image_scale),
                        )
                    }
                    ChoicePreference(
                        it.navigationMode,
                        rememberLabels(navigationModeChoices),
                        stringResource(MR.strings.navigation_mode),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeOptionsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = BunkoShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(bottom = 8.dp), content = content)
            }
        }
    }
}
