/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.bunko.uicore.theme.Contrast.AA
import dev.bunko.uicore.theme.Contrast.Lab
import dev.bunko.uicore.theme.Contrast.NON_TEXT
import dev.bunko.uicore.theme.Contrast.axis
import dev.bunko.uicore.theme.Contrast.ink
import dev.bunko.uicore.theme.Contrast.legible
import dev.bunko.uicore.theme.Contrast.place

@Immutable
data class AppScheme(
    val scheme: ColorScheme,
    val extra: ExtraColors,
)

fun Lab.color(): Color = Color(Contrast.toRgb(this))

fun Color.lab(): Lab = Contrast.toLab(toArgb())

fun appScheme(
    colors: PresetColors,
    isLight: Boolean,
): AppScheme {
    val palette = colors.palette
    val t = ThemeTokens.derive(palette)
    val grounds = t.grounds
    val muted = Contrast.along(t.bg, t.text, grounds, AA)
    val secondary = AccentRole.of(Contrast.toLab(colors.secondary), t)
    val tertiary = AccentRole.of(Contrast.toLab(colors.tertiary), t)
    val error = AccentRole.of(t.err, t)
    val base = if (isLight) lightColorScheme() else darkColorScheme()
    val scheme =
        base.copy(
            primary = t.accent.color(),
            onPrimary = t.onAccent.color(),
            primaryContainer = t.accentContainer.color(),
            onPrimaryContainer = t.onAccentContainer.color(),
            inversePrimary = t.inverseAccent.color(),
            secondary = secondary.color.color(),
            onSecondary = secondary.on.color(),
            secondaryContainer = secondary.container.color(),
            onSecondaryContainer = secondary.onContainer.color(),
            tertiary = tertiary.color.color(),
            onTertiary = tertiary.on.color(),
            tertiaryContainer = tertiary.container.color(),
            onTertiaryContainer = tertiary.onContainer.color(),
            background = t.bg.color(),
            onBackground = t.text.color(),
            surface = t.bg.color(),
            onSurface = t.text.color(),
            surfaceVariant = t.surface3.color(),
            onSurfaceVariant = muted.color(),
            surfaceTint = t.accent.color(),
            inverseSurface = t.inverseSurface.color(),
            inverseOnSurface = t.onInverse.color(),
            error = error.color.color(),
            onError = error.on.color(),
            errorContainer = error.container.color(),
            onErrorContainer = error.onContainer.color(),
            outline = Contrast.along(t.bg, t.text, grounds, NON_TEXT).color(),
            outlineVariant = t.divider.color(),
            scrim = Color.Black,
            surfaceBright = (if (isLight) t.surface else t.surface3).color(),
            surfaceDim = (if (isLight) t.surface3 else t.bg).color(),
            surfaceContainerLowest = t.bg.color(),
            surfaceContainerLow = t.surface.color(),
            surfaceContainer = t.surface1.color(),
            surfaceContainerHigh = t.surface2.color(),
            surfaceContainerHighest = t.surface3.color(),
        )
    return AppScheme(scheme, ExtraColors(isLight, softText(muted, t.text).color(), palette))
}

fun extraColorsOf(
    scheme: ColorScheme,
    isLight: Boolean,
): ExtraColors = ExtraColors(isLight, softText(scheme.onSurfaceVariant.lab(), scheme.onSurface.lab()).color(), null)

private fun softText(
    muted: Lab,
    text: Lab,
): Lab = Contrast.toward(muted, text, (axis(muted) + axis(text)) / 2.0)

private class AccentRole(
    val color: Lab,
    val on: Lab,
    val container: Lab,
    val onContainer: Lab,
) {
    companion object {
        fun of(
            seed: Lab,
            t: ThemeTokens,
        ): AccentRole {
            val color = legible(seed, t.grounds.take(4), AA)
            val container = ThemeTokens.container(t.bg, color, t.text)
            return AccentRole(
                color = color,
                on = ink(color, listOf(t.bg, t.text)),
                container = container,
                onContainer = legible(place(color, axis(t.text)), listOf(container), AA),
            )
        }
    }
}
