/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.theme

import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bunko.core.prefs.Preference
import dev.bunko.domain.ui.model.ThemeMode
import dev.bunko.domain.ui.service.UiPreferences
import dev.bunko.ui.rememberPresenter
import dev.bunko.uicore.theme.AppScheme
import dev.bunko.uicore.theme.DYNAMIC_THEME_ID
import dev.bunko.uicore.theme.LocalExtraColors
import dev.bunko.uicore.theme.PresetColors
import dev.bunko.uicore.theme.appScheme
import dev.bunko.uicore.theme.bothVersions
import dev.bunko.uicore.theme.extraColorsOf
import dev.bunko.uicore.theme.isKnownTheme
import dev.bunko.uicore.theme.themeOf
import dev.bunko.uicore.vm.ContextWrapper
import dev.bunko.uicore.vm.Presenter
import me.tatarka.inject.annotations.Inject

@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
val dynamicThemeSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val vm = rememberPresenter { appThemePresenter() }
    val (scheme, extra) = rememberAppScheme(vm)

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onBackground,
            LocalExtraColors provides extra,
            content = content,
        )
    }
}

@Composable
private fun rememberAppScheme(vm: AppThemePresenter): AppScheme {
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val lightTheme by vm.lightTheme.collectAsStateWithLifecycle()
    val darkTheme by vm.darkTheme.collectAsStateWithLifecycle()
    val pureBlack by vm.pureBlack.collectAsStateWithLifecycle()

    val isLight = when (themeMode) {
        ThemeMode.System -> !isSystemInDarkTheme()
        ThemeMode.Light -> true
        ThemeMode.Dark -> false
    }
    val themeId = if (isLight) lightTheme else darkTheme
    if (themeId == DYNAMIC_THEME_ID && dynamicThemeSupported) {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        return remember(isLight, pureBlack, configuration) { dynamicAppScheme(context, isLight, pureBlack) }
    }

    val theme = themeOf(themeId, isLight)
    val accents = vm.accents
    val primary by accents.primaryStateFlow.collectAsStateWithLifecycle()
    val secondary by accents.secondaryStateFlow.collectAsStateWithLifecycle()
    val tertiary by accents.tertiaryStateFlow.collectAsStateWithLifecycle()
    return remember(theme, primary, secondary, tertiary, pureBlack) {
        appScheme(theme.colors(pureBlack).withAccents(primary, secondary, tertiary), theme.isLight)
    }
}

fun PresetColors.withAccents(
    primary: Color,
    secondary: Color,
    tertiary: Color,
): PresetColors {
    fun Color.rgbOr(preset: Int) = if (isSpecified) toArgb() and 0xFFFFFF else preset
    return copy(
        accent = primary.rgbOr(accent),
        secondary = secondary.rgbOr(this.secondary),
        tertiary = tertiary.rgbOr(this.tertiary),
    )
}

@Inject
class AppThemePresenter(
    private val uiPreferences: UiPreferences,
    contextWrapper: ContextWrapper,
) : Presenter(contextWrapper) {

    val themeMode = uiPreferences.themeMode().asStateFlow()
    val lightTheme = uiPreferences.lightTheme().asStateFlow()
    val darkTheme = uiPreferences.darkTheme().asStateFlow()
    val pureBlack = uiPreferences.pureBlackDarkMode().asStateFlow()

    private val sharedAccents by lazy { uiPreferences.getAccentColors().asStateFlow(scope) }

    init {
        dropUnknownThemes()
        alignThemes()
    }

    val accents: AppColorsPreferenceState get() = sharedAccents

    private fun alignThemes() {
        val light = uiPreferences.lightTheme()
        val dark = uiPreferences.darkTheme()
        val (l, d) = bothVersions(if (dark.get() == 0) light.get() else dark.get())
        if (l != 0 && (light.get() != l || dark.get() != d)) {
            light.set(l)
            dark.set(d)
        }
        uiPreferences.getLightColors().run {
            primary.delete()
            secondary.delete()
            tertiary.delete()
        }
    }

    private fun dropUnknownThemes() {
        fun repair(
            id: Preference<Int>,
            isLight: Boolean,
            accents: AppColorsPreference,
        ) {
            if (isKnownTheme(id.get(), isLight, dynamicThemeSupported)) return
            id.delete()
            accents.primary.delete()
            accents.secondary.delete()
            accents.tertiary.delete()
        }
        repair(uiPreferences.lightTheme(), true, uiPreferences.getLightColors())
        repair(uiPreferences.darkTheme(), false, uiPreferences.getDarkColors())
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun dynamicAppScheme(
    context: Context,
    isLight: Boolean,
    pureBlack: Boolean,
): AppScheme {
    val system = if (isLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
    val scheme = if (!isLight && pureBlack) {
        system.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
        )
    } else {
        system
    }
    return AppScheme(scheme, extraColorsOf(scheme, isLight))
}
