/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import dev.bunko.i18n.MR
import dev.icerock.moko.resources.StringResource

data class PresetColors(
    val bg: Int,
    val surface: Int,
    val accent: Int,
    val text: Int,
    val secondary: Int,
    val tertiary: Int,
) {
    val palette: Palette get() = Palette.of(bg, surface, accent, text)
}

data class Theme(
    val id: Int,
    val key: String,
    val titleRes: StringResource,
    val isLight: Boolean,
    val colors: PresetColors,
) {
    fun colors(pureBlack: Boolean): PresetColors =
        if (!isLight && pureBlack) colors.copy(bg = PURE_BLACK_BG, surface = PURE_BLACK_SURFACE) else colors
}

const val DYNAMIC_THEME_ID = 100

const val PURE_BLACK_BG = 0x000000
const val PURE_BLACK_SURFACE = 0x0C0C0E

fun isKnownTheme(
    id: Int,
    isLight: Boolean,
    dynamicSupported: Boolean,
): Boolean =
    id == 0 ||
        (id == DYNAMIC_THEME_ID && dynamicSupported) ||
        themes.any { it.id == id && it.isLight == isLight }

fun bothVersions(chosen: Int): Pair<Int, Int> {
    if (chosen == DYNAMIC_THEME_ID) return DYNAMIC_THEME_ID to DYNAMIC_THEME_ID
    val key = themes.find { it.id == chosen }?.key ?: return chosen to chosen
    return themes.first { it.key == key && it.isLight }.id to themes.first { it.key == key && !it.isLight }.id
}

fun themeOf(
    id: Int,
    isLight: Boolean,
): Theme = themes.find { it.id == id && it.isLight == isLight } ?: themes.first { it.isLight == isLight }

private fun preset(
    lightId: Int,
    darkId: Int,
    key: String,
    title: StringResource,
    light: PresetColors,
    dark: PresetColors,
) = listOf(Theme(lightId, key, title, true, light), Theme(darkId, key, title, false, dark))

val themes: List<Theme> =
    preset(
        1, 3, "default", MR.strings.theme_default,
        PresetColors(0xFDFBFF, 0xFFFFFF, 0x0057CE, 0x1B1B1E, secondary = 0x0057CE, tertiary = 0x006E17),
        PresetColors(0x1B1B1E, 0x232327, 0xAEC6FF, 0xE4E2E6, secondary = 0xAEC6FF, tertiary = 0x7ADC77),
    ) +
        preset(
            31, 32, "washi", MR.strings.theme_washi,
            PresetColors(0xFAF5EA, 0xFFFCF5, 0x6B4E3D, 0x2B2520, secondary = 0x8A6A4F, tertiary = 0xC0392B),
            PresetColors(0x1E1A16, 0x27221D, 0xE3C3A8, 0xEDE3D7, secondary = 0xD9BFA3, tertiary = 0xFF8A73),
        ) +
        preset(
            33, 34, "matcha", MR.strings.theme_matcha,
            PresetColors(0xF6F8EE, 0xFBFCF6, 0x4A6B2A, 0x1D2118, secondary = 0x5D7A45, tertiary = 0x8E4A5C),
            PresetColors(0x161A12, 0x1E2419, 0xB4D68C, 0xE2E6D8, secondary = 0xA9C48F, tertiary = 0xF0B3C2),
        ) +
        preset(
            35, 36, "yozakura", MR.strings.theme_yozakura,
            PresetColors(0xFFF7FA, 0xFFFFFF, 0xA23B6E, 0x2A1C23, secondary = 0x8C5A74, tertiary = 0x9A5B00),
            PresetColors(0x1C1420, 0x241A29, 0xFFB1D3, 0xF0E1EA, secondary = 0xE6BFD2, tertiary = 0xFFC86B),
        ) +
        preset(
            37, 38, "aizome", MR.strings.theme_aizome,
            PresetColors(0xF6F7FC, 0xFFFFFF, 0x2F428F, 0x191B24, secondary = 0x4A5A99, tertiary = 0x8A5F0A),
            PresetColors(0x0F1322, 0x161B2E, 0xB3C3FF, 0xE1E3F2, secondary = 0xBEC6EA, tertiary = 0xF2C14E),
        ) +
        preset(
            39, 40, "kintsugi", MR.strings.theme_kintsugi,
            PresetColors(0xFAF8F3, 0xFFFDF8, 0x7A5A0E, 0x1F1C17, secondary = 0x6E6455, tertiary = 0x2E7D6B),
            PresetColors(0x151413, 0x1E1C1A, 0xE9C46A, 0xECE6DA, secondary = 0xCFC3A8, tertiary = 0x7FD1BA),
        ) +
        preset(
            41, 42, "arcade", MR.strings.theme_arcade,
            PresetColors(0xFCF7FF, 0xFFFFFF, 0xA01386, 0x1F1724, secondary = 0x6C3BAA, tertiary = 0x00788F),
            PresetColors(0x120E1F, 0x1A1530, 0xFF6FD8, 0xECE4F7, secondary = 0xB79CFF, tertiary = 0x4DE3FF),
        ) +
        preset(
            43, 44, "newsprint", MR.strings.theme_newsprint,
            PresetColors(0xF7F6F2, 0xFDFCF9, 0x1C1C1C, 0x1C1C1C, secondary = 0x4A4A4A, tertiary = 0xC8102E),
            PresetColors(0x161616, 0x1F1F1F, 0xEDEDED, 0xE8E8E8, secondary = 0xBDBDBD, tertiary = 0xFF6B6B),
        ) +
        preset(
            45, 46, "coral-reef", MR.strings.theme_coral_reef,
            PresetColors(0xFFF8F6, 0xFFFFFF, 0xB8432F, 0x251A18, secondary = 0xA35A4A, tertiary = 0x006A71),
            PresetColors(0x0D1B24, 0x13242F, 0xFF9E87, 0xE3EDF2, secondary = 0xF0B9AC, tertiary = 0x6ADBE3),
        )
