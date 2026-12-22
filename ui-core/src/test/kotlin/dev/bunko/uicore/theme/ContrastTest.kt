/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import dev.bunko.uicore.theme.Contrast.AA
import dev.bunko.uicore.theme.Contrast.Lab
import dev.bunko.uicore.theme.Contrast.axis
import dev.bunko.uicore.theme.Contrast.chroma
import dev.bunko.uicore.theme.Contrast.contrast
import dev.bunko.uicore.theme.Contrast.hue
import dev.bunko.uicore.theme.Contrast.inGamut
import dev.bunko.uicore.theme.Contrast.legible
import dev.bunko.uicore.theme.Contrast.place
import dev.bunko.uicore.theme.Contrast.rendered
import dev.bunko.uicore.theme.Contrast.span
import dev.bunko.uicore.theme.Contrast.toLab
import dev.bunko.uicore.theme.Contrast.toRgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ContrastTest {
    @Test
    fun thePathRunsFromBlackToWhiteThroughTheOrigin() {
        val black = Lab(0.0, 0.0, 0.0)
        val white = Lab(1.0, 0.0, 0.0)
        assertTrue(abs(axis(black) + 1.0) < 1e-9)
        assertTrue(abs(axis(white) - 1.0) < 1e-6)
        assertTrue(abs(contrast(black, white) - 21.0) < 1e-3)
        val origin = place(Lab(0.5, 0.0, 0.0), 0.0)
        assertTrue(abs(contrast(origin, black) - sqrt(21.0)) < 1e-3)
        assertTrue(abs(contrast(origin, white) - sqrt(21.0)) < 1e-3)
        assertTrue(abs(span(21.0) - 2.0) < 1e-12)
    }

    @Test
    fun contrastIsTheWcagRatio() {
        val rng = Lcg(7)
        repeat(2000) {
            val a = rng.rgb()
            val b = rng.rgb()
            val want = wcag(a, b)
            val got = contrast(toLab(a), toLab(b))
            assertTrue(abs(got - want) / want < 1e-6, "${hex(a)} ${hex(b)}: $got vs $want")
        }
    }

    @Test
    fun bytesSurviveTheRoundTrip() {
        for (v in 0..255) {
            val grey = rgb(v, v, v)
            assertEquals(grey, toRgb(toLab(grey)) and 0xFFFFFF)
        }
        for (r in 0..255 step 15) {
            for (g in 0..255 step 15) {
                for (b in 0..255 step 15) {
                    assertEquals(rgb(r, g, b), toRgb(toLab(rgb(r, g, b))) and 0xFFFFFF)
                }
            }
        }
        for (c in intArrayOf(0xe65a96, 0x0057ce, 0x11ff03, 0xfff59d)) {
            assertEquals(c, toRgb(toLab(c)) and 0xFFFFFF)
        }
        assertEquals(0xFF, toRgb(toLab(0x123456)) ushr 24)
    }

    @Test
    fun outOfGamutColoursKeepLightnessAndHueAndLoseChroma() {
        val wild = Lab(0.7, 0.4, 0.1)
        assertFalse(inGamut(wild))
        val mapped = toLab(toRgb(wild))
        assertTrue(abs(mapped.l - wild.l) < 0.01)
        assertTrue(abs(hue(mapped) - hue(wild)) < 2.0)
        assertTrue(chroma(mapped) < chroma(wild))
    }

    @Test
    fun legibleKeepsWhatReadsAndMovesWhatDoesNot() {
        val white = toLab(0xffffff)
        val navy = toLab(0x000080)
        assertSame(navy, legible(navy, listOf(white), AA))
        val seed = toLab(0xfff59d)
        val pale = legible(seed, listOf(white), AA)
        assertTrue(contrast(rendered(pale), white) >= AA)
        assertTrue(abs(hue(pale) - hue(seed)) < 1.0)
    }

    @Test
    fun legibleChangesLightnessNoMoreThanNeeded() {
        val white = toLab(0xffffff)
        val ratio = contrast(rendered(legible(toLab(0xfff59d), listOf(white), AA)), white)
        assertTrue(ratio >= AA && ratio < AA * 1.03, "$ratio")
    }

    @Test
    fun legibleReadsAgainstSeveralGrounds() {
        val grounds = listOf(toLab(0xffffff), toLab(0xebebdc))
        val got = rendered(legible(toLab(0x78c8ff), grounds, AA))
        assertTrue(grounds.all { contrast(got, it) >= AA })
    }

    @Test
    fun aSweepOfAccentsReadsOnEveryFixtureBackground() {
        var moved = 0
        for (bg in Fixture.backgrounds.values) {
            for (accent in sweep()) {
                val safe = toRgb(legible(toLab(accent), listOf(toLab(bg)), AA)) and 0xFFFFFF
                val ratio = wcag(safe, bg)
                assertTrue(ratio >= AA, "${hex(accent)} on ${hex(bg)}: ${hex(safe)} at $ratio")
                if (wcag(accent, bg) >= AA) {
                    assertEquals(accent, safe)
                } else {
                    moved++
                    assertTrue(ratio < AA * 1.1, "${hex(accent)} on ${hex(bg)}: ${hex(safe)} overshoots at $ratio")
                    val (a, s) = toLab(accent) to toLab(safe)
                    if (chroma(s) > 0.03) {
                        val d = abs(hue(a) - hue(s))
                        assertTrue(min(d, 360.0 - d) < 3.0, "${hex(accent)} on ${hex(bg)}: hue moved to ${hex(safe)}")
                    }
                }
            }
        }
        assertTrue(moved > 100)
    }

    @Test
    fun randomAccentsReadOnRandomGrounds() {
        val rng = Lcg(11)
        repeat(300) {
            val accent = rng.rgb()
            val bg = rng.rgb()
            val safe = toRgb(legible(toLab(accent), listOf(toLab(bg)), AA)) and 0xFFFFFF
            assertTrue(wcag(safe, bg) >= AA, "${hex(accent)} on ${hex(bg)}: ${hex(safe)}")
        }
    }

    @Test
    fun theSafeAccentMatchesTheSharedFixture() {
        var checked = 0
        for (expected in Fixture.expected) {
            val dominant = expected.dominant ?: continue
            for (scheme in expected.schemes) {
                val bg = Fixture.backgrounds.getValue(scheme.theme)
                val safe = toRgb(legible(toLab(dominant), listOf(toLab(bg)), AA)) and 0xFFFFFF
                assertEquals(hex(scheme.primary), hex(safe), "${expected.cover} on ${scheme.theme}")
                checked++
            }
        }
        assertEquals(8 * 19, checked)
    }

    private fun sweep(): List<Int> =
        (0 until 360 step 10).flatMap { h ->
            listOf(0.95 to 0.12, 0.85 to 0.2, 0.6 to 0.2, 0.45 to 0.15, 0.3 to 0.1).map { (l, c) ->
                val r = Math.toRadians(h.toDouble())
                toRgb(Lab(l, c * cos(r), c * sin(r))) and 0xFFFFFF
            }
        }

    private class Lcg(
        private var state: Long,
    ) {
        fun next(): Int {
            state = state * 6364136223846793005L + 1442695040888963407L
            return (state ushr 56).toInt()
        }

        fun rgb(): Int = rgb(next(), next(), next())
    }

    companion object {
        fun rgb(
            r: Int,
            g: Int,
            b: Int,
        ): Int = (r shl 16) or (g shl 8) or b

        fun hex(rgb: Int): String = "#%06x".format(rgb and 0xFFFFFF)

        fun wcag(
            a: Int,
            b: Int,
        ): Double {
            fun lum(c: Int): Double {
                val channel = { shift: Int -> Contrast.decode(((c shr shift) and 0xFF) / 255.0) }
                return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
            }
            return (max(lum(a), lum(b)) + 0.05) / (min(lum(a), lum(b)) + 0.05)
        }
    }
}
