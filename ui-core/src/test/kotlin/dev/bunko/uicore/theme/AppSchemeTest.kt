/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.bunko.uicore.theme.Contrast.AA
import dev.bunko.uicore.theme.Contrast.AAA
import dev.bunko.uicore.theme.Contrast.NON_TEXT
import dev.bunko.uicore.theme.ContrastTest.Companion.hex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppSchemeTest {
    private class Variant(
        val name: String,
        val theme: Theme,
        val pureBlack: Boolean,
    ) {
        val colors = theme.colors(pureBlack)
        val app = appScheme(colors, theme.isLight)
        val fixtureId = theme.key + (if (theme.isLight) "-light" else "") + (if (pureBlack) "-black" else "")
    }

    private val variants =
        themes.flatMap { theme ->
            listOf(false, true).filter { !it || !theme.isLight }.map { Variant("${theme.key}/${theme.id}${if (it) "/black" else ""}", theme, it) }
        }

    private fun Color.rgb() = toArgb() and 0xFFFFFF

    @Test
    fun `every preset is the desktop's, on pure black too`() {
        val fixture = ThemeFixture.variants.associateBy { it.id }
        assertEquals(fixture.keys, variants.map { it.fixtureId }.toSet())
        for (v in variants) {
            val (bg, surface, accent, text) = fixture.getValue(v.fixtureId).palette
            assertEquals(listOf(bg, surface, accent, text).map(::hex), listOf(v.colors.bg, v.colors.surface, v.colors.accent, v.colors.text).map(::hex), v.name)
        }
    }

    @Test
    fun `the scheme takes the desktop's tokens`() {
        for (v in variants) {
            val tokens = ThemeFixture.variants.first { it.id == v.fixtureId }.tokens.toMap()
            val s = v.app.scheme
            listOf(
                "--bg" to s.background, "--text" to s.onSurface, "--accent" to s.primary, "--on-accent" to s.onPrimary,
                "--accent-container" to s.primaryContainer, "--on-accent-container" to s.onPrimaryContainer,
                "--surface" to s.surfaceContainerLow, "--surface-1" to s.surfaceContainer, "--surface-2" to s.surfaceContainerHigh,
                "--surface-3" to s.surfaceContainerHighest, "--divider" to s.outlineVariant, "--err" to s.error, "--on-err" to s.onError,
                "--inverse-surface" to s.inverseSurface, "--on-inverse" to s.onInverse(), "--inverse-accent" to s.inversePrimary,
            ).forEach { (name, color) -> assertEquals(hex(tokens.getValue(name)), hex(color.rgb()), "${v.name} $name") }
        }
    }

    private fun ColorScheme.onInverse() = inverseOnSurface

    @Test
    fun `every text role reads on its grounds`() {
        for (v in variants) {
            val s = v.app.scheme
            fun reads(
                ink: Color,
                fill: Color,
                ratio: Double,
                what: String,
            ) {
                val got = Contrast.ratio(ink.rgb(), fill.rgb())
                assertTrue(got >= ratio - 1e-9, "${v.name}: $what is ${"%.2f".format(got)}:1")
            }
            val surfaces =
                mapOf(
                    "background" to s.background, "surface" to s.surface, "surfaceContainerLowest" to s.surfaceContainerLowest,
                    "surfaceContainerLow" to s.surfaceContainerLow, "surfaceContainer" to s.surfaceContainer,
                    "surfaceContainerHigh" to s.surfaceContainerHigh, "surfaceContainerHighest" to s.surfaceContainerHighest,
                    "surfaceVariant" to s.surfaceVariant, "surfaceBright" to s.surfaceBright, "surfaceDim" to s.surfaceDim,
                )
            for ((name, fill) in surfaces) {
                reads(s.onSurface, fill, AAA, "onSurface on $name")
                reads(s.onBackground, fill, AAA, "onBackground on $name")
                reads(s.onSurfaceVariant, fill, AA, "onSurfaceVariant on $name")
                reads(v.app.extra.softText, fill, AA, "softText on $name")
                reads(s.outline, fill, NON_TEXT, "outline on $name")
            }
            for (name in listOf("background", "surface", "surfaceContainerLowest", "surfaceContainerLow", "surfaceContainer", "surfaceContainerHigh")) {
                val fill = surfaces.getValue(name)
                reads(s.primary, fill, AA, "primary on $name")
                reads(s.secondary, fill, AA, "secondary on $name")
                reads(s.tertiary, fill, AA, "tertiary on $name")
                reads(s.error, fill, AA, "error on $name")
            }
            reads(s.onPrimary, s.primary, AA, "onPrimary")
            reads(s.onPrimaryContainer, s.primaryContainer, AA, "onPrimaryContainer")
            reads(s.onSecondary, s.secondary, AA, "onSecondary")
            reads(s.onSecondaryContainer, s.secondaryContainer, AA, "onSecondaryContainer")
            reads(s.onTertiary, s.tertiary, AA, "onTertiary")
            reads(s.onTertiaryContainer, s.tertiaryContainer, AA, "onTertiaryContainer")
            reads(s.onError, s.error, AA, "onError")
            reads(s.onErrorContainer, s.errorContainer, AA, "onErrorContainer")
            reads(s.inverseOnSurface, s.inverseSurface, AA, "inverseOnSurface")
            reads(s.inversePrimary, s.inverseSurface, AA, "inversePrimary on inverseSurface")
            assertEquals(v.theme.isLight, v.app.extra.isLight, v.name)
            assertEquals(v.colors.palette, v.app.extra.palette, v.name)
        }
    }

    @Test
    fun `an accent the user picks is settled to read, as the preset's is`() {
        val theme = themes.first { it.key == "default" && it.isLight }
        for (picked in listOf(0xFFF59D, 0x00BCD4, 0x202020, 0xFFFFFF)) {
            val s = appScheme(theme.colors.copy(accent = picked, secondary = picked, tertiary = picked), true).scheme
            for (fill in listOf(s.background, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh)) {
                for (ink in listOf(s.primary, s.secondary, s.tertiary)) {
                    assertTrue(Contrast.ratio(ink.rgb(), fill.rgb()) >= AA - 1e-9, "${hex(picked)}: ${hex(ink.rgb())} on ${hex(fill.rgb())}")
                }
            }
            assertTrue(Contrast.ratio(s.onPrimary.rgb(), s.primary.rgb()) >= AA - 1e-9, hex(picked))
        }
    }

    @Test
    fun `readable is the stronger of black and white, as the cover accent's was`() {
        assertEquals(0xFFFFFF, Contrast.readable(0x0057CE) and 0xFFFFFF)
        assertEquals(0x000000, Contrast.readable(0xFFF176) and 0xFFFFFF)
        assertEquals(0x000000, Contrast.readable(0x767676) and 0xFFFFFF)
        assertEquals(0xFFFFFF, Contrast.readable(0x757575) and 0xFFFFFF)
        assertEquals(0xFF, Contrast.readable(0x123456) ushr 24)
    }
}
