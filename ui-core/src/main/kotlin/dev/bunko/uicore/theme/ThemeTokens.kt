/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import dev.bunko.uicore.theme.Contrast.AA
import dev.bunko.uicore.theme.Contrast.AAA
import dev.bunko.uicore.theme.Contrast.Lab
import dev.bunko.uicore.theme.Contrast.Primary
import dev.bunko.uicore.theme.Contrast.axis
import dev.bunko.uicore.theme.Contrast.chroma
import dev.bunko.uicore.theme.Contrast.hue
import dev.bunko.uicore.theme.Contrast.ink
import dev.bunko.uicore.theme.Contrast.legible
import dev.bunko.uicore.theme.Contrast.place
import dev.bunko.uicore.theme.Contrast.side
import dev.bunko.uicore.theme.Contrast.span
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.withSign

data class Palette(
    val bg: Lab,
    val surface: Lab,
    val accent: Lab,
    val text: Lab,
) {
    companion object {
        fun of(
            bg: Int,
            surface: Int,
            accent: Int,
            text: Int,
        ): Palette = Palette(Contrast.toLab(bg), Contrast.toLab(surface), Contrast.toLab(accent), Contrast.toLab(text))
    }
}

data class ThemeTokens(
    val bg: Lab,
    val surface: Lab,
    val text: Lab,
    val accent: Lab,
    val surface1: Lab,
    val surface2: Lab,
    val surface3: Lab,
    val divider: Lab,
    val outline: Lab,
    val accentContainer: Lab,
    val mutedColor: Lab,
    val softText: Lab,
    val onAccent: Lab,
    val onAccentContainer: Lab,
    val onAccentContainerMuted: Lab,
    val ok: Lab,
    val okContainer: Lab,
    val err: Lab,
    val errContainer: Lab,
    val warn: Lab,
    val onErr: Lab,
    val onErrMuted: Lab,
    val inverseSurface: Lab,
    val onInverse: Lab,
    val onInverseMuted: Lab,
    val inverseAccent: Lab,
) {
    val grounds: List<Lab> get() = listOf(bg, surface, surface1, surface2, surface3)

    fun named(): List<Pair<String, Lab>> =
        listOf(
            "--bg" to bg,
            "--surface" to surface,
            "--text" to text,
            "--accent" to accent,
            "--surface-1" to surface1,
            "--surface-2" to surface2,
            "--surface-3" to surface3,
            "--divider" to divider,
            "--outline" to outline,
            "--accent-container" to accentContainer,
            "--muted-color" to mutedColor,
            "--soft-text" to softText,
            "--on-accent" to onAccent,
            "--on-accent-container" to onAccentContainer,
            "--on-accent-container-muted" to onAccentContainerMuted,
            "--ok" to ok,
            "--ok-container" to okContainer,
            "--err" to err,
            "--err-container" to errContainer,
            "--warn" to warn,
            "--on-err" to onErr,
            "--on-err-muted" to onErrMuted,
            "--inverse-surface" to inverseSurface,
            "--on-inverse" to onInverse,
            "--on-inverse-muted" to onInverseMuted,
            "--inverse-accent" to inverseAccent,
        )

    companion object {
        private const val SURFACES = 3
        private const val SETTLE_PASSES = 4

        private val statusRatio = sqrt(AA * AAA)

        fun derive(base: Palette): ThemeTokens {
            val p = settled(base)
            val l = ladder(p)
            val grounds = under(p, l)
            val tints = listOf(p.bg, p.text)
            val accentContainer = container(p.bg, p.accent, p.text)
            val onAccentContainer = legible(place(p.accent, axis(p.text)), listOf(accentContainer), AA)
            val ok = status(p, grounds, Primary.Green)
            val err = status(p, grounds, Primary.Red)
            val warn = status(p, grounds, Primary.Yellow)
            val onErr = ink(err, tints)
            val muted = Contrast.along(p.bg, p.text, grounds, AA)
            val inverse = place(p.text, -axis(p.bg))
            val onInverse = ink(inverse, tints)
            return ThemeTokens(
                bg = base.bg,
                surface = base.surface,
                text = p.text,
                accent = p.accent,
                surface1 = l.surfaces[0],
                surface2 = l.surfaces[1],
                surface3 = l.surfaces[2],
                divider = towardBy(p.surface, p.text, l.step),
                outline = container(p.bg, p.text, p.text),
                accentContainer = accentContainer,
                mutedColor = muted,
                softText = Contrast.toward(muted, p.text, (axis(muted) + axis(p.text)) / 2.0),
                onAccent = ink(p.accent, tints),
                onAccentContainer = onAccentContainer,
                onAccentContainerMuted = Contrast.along(accentContainer, onAccentContainer, listOf(accentContainer), AA),
                ok = ok,
                okContainer = container(p.surface, ok, ok),
                err = err,
                errContainer = container(p.surface, err, err),
                warn = warn,
                onErr = onErr,
                onErrMuted = Contrast.along(err, onErr, listOf(err), AA),
                inverseSurface = inverse,
                onInverse = onInverse,
                onInverseMuted = Contrast.along(inverse, onInverse, listOf(inverse), AA),
                inverseAccent = legible(p.accent, listOf(inverse), AA),
            )
        }

        fun tintedSurfaces(
            base: Palette,
            accent: Lab,
        ): List<Lab> = ladder(settled(base).copy(accent = accent)).surfaces

        internal fun container(
            ground: Lab,
            colour: Lab,
            ink: Lab,
        ): Lab = towardBy(ground, colour, room(ground, ink, AA) / 2.0)

        private class Ladder(
            val surfaces: List<Lab>,
            val step: Double,
        )

        private fun towardBy(
            from: Lab,
            to: Lab,
            distance: Double,
        ): Lab {
            val x = axis(from)
            return Contrast.toward(from, to, x + distance.withSign(axis(to) - x))
        }

        private fun room(
            ground: Lab,
            ink: Lab,
            ratio: Double,
        ): Double = (abs(axis(ink) - axis(ground)) - span(ratio)).coerceAtLeast(0.0)

        private fun ladder(p: Palette): Ladder {
            val step = room(p.surface, p.text, AAA) / (SURFACES + 1)
            val aim = Contrast.mix(p.text, p.accent, 0.5)
            return Ladder(List(SURFACES) { k -> towardBy(p.surface, aim, step * (k + 1)) }, step)
        }

        private fun under(
            p: Palette,
            l: Ladder,
        ): List<Lab> = listOf(p.bg, p.surface, l.surfaces[0], l.surfaces[1])

        private fun settled(base: Palette): Palette {
            var p = base
            repeat(SETTLE_PASSES) {
                val grounds = under(p, ladder(p))
                val text = legible(p.text, grounds, AAA)
                val accent = legible(p.accent, grounds, AA)
                val same =
                    Contrast.toRgb(text) == Contrast.toRgb(p.text) && Contrast.toRgb(accent) == Contrast.toRgb(p.accent)
                p = p.copy(text = text, accent = accent)
                if (same) return p
            }
            return p
        }

        private fun status(
            p: Palette,
            grounds: List<Lab>,
            primary: Primary,
        ): Lab {
            val pure = primary.lab()
            val seed = Contrast.lch(p.bg.l, chroma(pure) / 2.0, hue(pure))
            return Contrast.settle(seed, grounds, statusRatio, -side(p.bg))
        }
    }
}
