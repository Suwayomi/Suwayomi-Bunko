/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.diamondedge.logging.logging
import dev.bunko.domain.manga.model.Manga
import dev.bunko.ui.manga.accent.CoverAccents
import dev.bunko.uicore.theme.BunkoMotion
import dev.bunko.uicore.theme.Contrast
import dev.bunko.uicore.theme.Palette
import dev.bunko.uicore.theme.ThemeTokens
import dev.bunko.uicore.theme.color
import dev.bunko.uicore.theme.extraColors
import dev.bunko.uicore.theme.lab
import dev.bunko.uicore.theme.atTone
import dev.bunko.uicore.theme.tone
import kotlinx.coroutines.delay

private val log = logging()

private const val SAMPLE_SIZE = 32
private const val HUE_BINS = 24

private val AccentSpec = tween<Color>(durationMillis = BunkoMotion.ACCENT_MS)

private const val ACCENT_SNAP_MS = BunkoMotion.SHORT_MS.toLong()

@Composable
fun CoverAccentTheme(
    mangaId: Long,
    manga: Manga?,
    accents: CoverAccents,
    content: @Composable (onCoverBitmap: (Bitmap) -> Unit) -> Unit,
) {
    val base = MaterialTheme.colorScheme
    val background = base.background.toArgb()
    val palette = MaterialTheme.extraColors.palette
    val accent by remember(accents, mangaId) { accents.accentOf(mangaId) }.collectAsStateWithLifecycle(accents.accentNow(mangaId))
    val colors by produceState(accent?.let { accents.colorsNow(it, background, palette) }, accents, accent, background, palette) {
        value = accent?.let { accents.colors(it, background, palette) }
    }
    var entering by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(ACCENT_SNAP_MS)
        entering = false
    }
    val target = remember(base, colors) { colors?.let(base::withAccent) ?: base }
    val scheme = target.animated(if (entering) snap() else AccentSpec)
    val onCoverBitmap = remember(accents, manga) {
        { bitmap: Bitmap -> if (manga != null && !accents.isCurrent(manga)) accents.record(manga, bitmap) }
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        content(onCoverBitmap)
    }
}

@Composable
private fun ColorScheme.animated(spec: AnimationSpec<Color>): ColorScheme {
    val primary by animateColorAsState(primary, spec, label = "primary")
    val onPrimary by animateColorAsState(onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondaryContainer by animateColorAsState(secondaryContainer, spec, label = "secondaryContainer")
    val onSecondaryContainer by animateColorAsState(onSecondaryContainer, spec, label = "onSecondaryContainer")
    val container by animateColorAsState(surfaceContainer, spec, label = "surfaceContainer")
    val containerHigh by animateColorAsState(surfaceContainerHigh, spec, label = "surfaceContainerHigh")
    val containerHighest by animateColorAsState(surfaceContainerHighest, spec, label = "surfaceContainerHighest")
    return remember(
        this, primary, onPrimary, primaryContainer, onPrimaryContainer, secondaryContainer, onSecondaryContainer,
        container, containerHigh, containerHighest,
    ) {
        copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            surfaceContainer = container,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            surfaceVariant = containerHighest,
        )
    }
}

internal fun dominantColor(bitmap: Bitmap): Color? {
    val small = runCatching {
        Bitmap.createScaledBitmap(bitmap.copy(Bitmap.Config.ARGB_8888, false), SAMPLE_SIZE, SAMPLE_SIZE, true)
    }.getOrElse {
        log.warn(it) { "Could not sample the cover" }
        return null
    }
    val pixels = IntArray(SAMPLE_SIZE * SAMPLE_SIZE)
    small.getPixels(pixels, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE)
    return dominantColor(pixels)
}

internal fun dominantColor(pixels: IntArray): Color? {
    val weight = FloatArray(HUE_BINS)
    val rgb = Array(HUE_BINS) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (pixel in pixels) {
        if (android.graphics.Color.alpha(pixel) < 200) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (hsv[1] < 0.3f || hsv[2] < 0.25f) continue
        val w = hsv[1] * hsv[2]
        val bin = (hsv[0] / 360f * HUE_BINS).toInt() % HUE_BINS
        weight[bin] += w
        rgb[bin][0] += android.graphics.Color.red(pixel) * w
        rgb[bin][1] += android.graphics.Color.green(pixel) * w
        rgb[bin][2] += android.graphics.Color.blue(pixel) * w
    }
    val best = weight.indices.maxBy { weight[it] }
    if (weight[best] < 1f) return null
    val (r, g, b) = rgb[best].map { it / weight[best] / 255f }
    return Color(r, g, b)
}

internal fun contrastSafeAccent(
    accent: Color,
    background: Color,
): Color =
    Color(
        Contrast.toRgb(
            Contrast.legible(
                Contrast.toLab(accent.toArgb()),
                listOf(Contrast.toLab(background.toArgb())),
                Contrast.AA,
            ),
        ),
    )

@Immutable
internal data class AccentColors(
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val onContainer: Color,
    val surfaces: List<Color>? = null,
)

internal fun accentColors(
    accent: Color,
    background: Color,
    palette: Palette? = null,
): AccentColors {
    val dark = background.tone() < 50
    return AccentColors(
        primary = accent,
        onPrimary = Color(Contrast.readable(accent.toArgb())),
        container = accent.atTone(if (dark) 30.0 else 90.0),
        onContainer = accent.atTone(if (dark) 90.0 else 10.0),
        surfaces = palette?.let { ThemeTokens.tintedSurfaces(it, accent.lab()).map { lab -> lab.color() } },
    )
}

internal fun ColorScheme.withAccent(colors: AccentColors): ColorScheme =
    copy(
        primary = colors.primary,
        onPrimary = colors.onPrimary,
        primaryContainer = colors.container,
        onPrimaryContainer = colors.onContainer,
        secondaryContainer = colors.container,
        onSecondaryContainer = colors.onContainer,
        surfaceTint = colors.primary,
    ).let { scheme ->
        val (container, high, highest) = colors.surfaces ?: return@let scheme
        scheme.copy(
            surfaceContainer = container,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest,
            surfaceVariant = highest,
        )
    }

internal fun ColorScheme.withAccent(
    accent: Color,
    background: Color,
): ColorScheme = withAccent(accentColors(accent, background))
