/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import dev.bunko.uicore.theme.ContrastTest.Companion.hex
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemeTokensTest {
    private fun rgb(lab: Contrast.Lab) = Contrast.toRgb(lab) and 0xFFFFFF

    @Test
    fun everyVariantDerivesTheDesktopsTokens() {
        assertEquals(27, ThemeFixture.variants.size)
        for (variant in ThemeFixture.variants) {
            val got = ThemeTokens.derive(ThemeFixture.palette(variant)).named().map { (name, lab) -> name to hex(rgb(lab)) }
            assertEquals(variant.tokens.map { (name, rgb) -> name to hex(rgb) }, got, variant.id)
        }
    }

    @Test
    fun coverAccentsTintTheSurfacesAsOnTheDesktop() {
        for (variant in ThemeFixture.variants) {
            val base = ThemeFixture.palette(variant)
            for (tint in variant.tinted) {
                val got = ThemeTokens.tintedSurfaces(base, Contrast.toLab(tint.accent)).map { hex(rgb(it)) }
                assertEquals(tint.surfaces.map(::hex), got, "${variant.id} ${hex(tint.accent)}")
            }
        }
    }
}
