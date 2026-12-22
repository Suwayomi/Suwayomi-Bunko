/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.settings

import dev.bunko.ui.base.screen.BaseScreen
import dev.bunko.ui.base.ListScreen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunko.domain.ui.model.ThemeMode
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.i18n.MR
import dev.bunko.ui.base.prefs.ColorPreference
import dev.bunko.ui.base.prefs.SwitchPreference
import dev.bunko.ui.base.theme.AppColorsPreferenceState
import dev.bunko.ui.base.theme.asStateFlow
import dev.bunko.ui.base.theme.getAccentColors
import dev.bunko.ui.viewModel
import dev.bunko.uicore.prefs.PreferenceMutableStateFlow
import dev.bunko.uicore.resources.stringResource
import dev.bunko.uicore.theme.appScheme
import dev.bunko.uicore.theme.extraColors
import dev.bunko.uicore.theme.themeOf
import dev.bunko.uicore.theme.themes
import dev.bunko.uicore.theme.DYNAMIC_THEME_ID
import dev.bunko.uicore.theme.bothVersions
import dev.bunko.ui.base.theme.dynamicThemeSupported
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.ViewModel
import me.tatarka.inject.annotations.Inject

class SettingsAppearanceScreen : BaseScreen() {
    @Composable
    override fun Content() {
        val vm = viewModel { themesViewModel() }
        SettingsAppearanceScreenContent(
            activeColors = vm.colors,
            themeMode = vm.themeMode,
            lightTheme = vm.lightTheme,
            darkTheme = vm.darkTheme,
            pureBlack = vm.pureBlack,
        )
    }
}

@Inject
class ThemesViewModel(
    private val uiPreferences: UiPreferences,
    contextWrapper: ContextWrapper,
) : ViewModel(contextWrapper) {
    val themeMode = uiPreferences.themeMode().asStateFlow()
    val lightTheme = uiPreferences.lightTheme().asStateFlow()
    val darkTheme = uiPreferences.darkTheme().asStateFlow()
    val pureBlack = uiPreferences.pureBlackDarkMode().asStateFlow()
    val colors = uiPreferences.getAccentColors().asStateFlow(scope)
}

@Composable
fun SettingsAppearanceScreenContent(
    activeColors: AppColorsPreferenceState,
    themeMode: PreferenceMutableStateFlow<ThemeMode>,
    lightTheme: PreferenceMutableStateFlow<Int>,
    darkTheme: PreferenceMutableStateFlow<Int>,
    pureBlack: PreferenceMutableStateFlow<Boolean>,
) {
    val current = MaterialTheme.colorScheme
    val isLight = MaterialTheme.extraColors.isLight
    val themesForCurrentMode = remember(isLight) {
        themes.filter { it.isLight == isLight }
    }
    val currentLightTheme by lightTheme.collectAsStateWithLifecycle()
    val currentDarkTheme by darkTheme.collectAsStateWithLifecycle()
    val currentMode by themeMode.collectAsStateWithLifecycle()
    val pureBlackOn by pureBlack.collectAsStateWithLifecycle()
    val dynamicSelected = dynamicThemeSupported &&
        (if (isLight) currentLightTheme else currentDarkTheme) == DYNAMIC_THEME_ID

    ListScreen(stringResource(MR.strings.settings_appearance_screen)) {
        item {
            PreferenceSectionHeader(stringResource(MR.strings.theme))
            val modes = listOf(
                ThemeMode.System to stringResource(MR.strings.theme_system),
                ThemeMode.Light to stringResource(MR.strings.theme_light),
                ThemeMode.Dark to stringResource(MR.strings.theme_dark),
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                        selected = currentMode == mode,
                        onClick = { themeMode.value = mode },
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) { Text(label) }
                }
            }
        }
        if (!isLight) {
            item {
                SwitchPreference(
                    preference = pureBlack,
                    title = stringResource(MR.strings.theme_pure_black),
                    subtitle = stringResource(MR.strings.theme_pure_black_sub),
                )
            }
        }
        item {
            PreferenceSectionHeader(stringResource(MR.strings.preset_themes))
            LazyRow(
                modifier = Modifier.padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (dynamicThemeSupported) {
                    item(key = DYNAMIC_THEME_ID) {
                        val context = LocalContext.current
                        val system = remember(isLight, LocalConfiguration.current) {
                            if (isLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
                        }
                        ThemePreviewCard(
                            colors = if (pureBlackOn && !isLight) system.copy(background = Color.Black) else system,
                            title = stringResource(MR.strings.theme_dynamic),
                            selected = dynamicSelected,
                            onClick = {
                                lightTheme.value = DYNAMIC_THEME_ID
                                darkTheme.value = DYNAMIC_THEME_ID
                                activeColors.clear()
                            },
                        )
                    }
                }
                items(themesForCurrentMode, key = { it.id }) { theme ->
                    val chosen = themeOf(if (isLight) currentLightTheme else currentDarkTheme, isLight)
                    val isSelected = !dynamicSelected && theme == chosen
                    val preset = remember(theme, pureBlackOn) { appScheme(theme.colors(pureBlackOn), theme.isLight).scheme }
                    ThemePreviewCard(
                        colors = if (isSelected) current else preset,
                        title = stringResource(theme.titleRes),
                        selected = isSelected,
                        onClick = {
                            val (light, dark) = bothVersions(theme.id)
                            lightTheme.value = light
                            darkTheme.value = dark
                            activeColors.clear()
                        },
                    )
                }
            }
        }
        if (dynamicSelected) {
            item {
                PreferenceSectionHeader(stringResource(MR.strings.theme_colors))
                Text(
                    stringResource(MR.strings.theme_dynamic_colors_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        } else {
            item {
                PreferenceSectionHeader(stringResource(MR.strings.theme_colors))
            }
            item {
                ColorPreference(
                    preference = activeColors.primaryStateFlow,
                    title = stringResource(MR.strings.color_primary),
                    subtitle = stringResource(MR.strings.color_primary_sub),
                    unsetColor = current.primary,
                )
            }
            item {
                ColorPreference(
                    preference = activeColors.secondaryStateFlow,
                    title = stringResource(MR.strings.color_secondary),
                    subtitle = stringResource(MR.strings.color_secondary_sub),
                    unsetColor = current.secondary,
                )
            }
            item {
                ColorPreference(
                    preference = activeColors.tertiaryStateFlow,
                    title = stringResource(MR.strings.color_tertiary),
                    subtitle = stringResource(MR.strings.color_tertiary_sub),
                    unsetColor = current.tertiary,
                )
            }
        }
    }
}
