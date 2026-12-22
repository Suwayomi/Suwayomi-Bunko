/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.components

import dev.bunko.uicore.theme.BunkoShapes
import dev.bunko.uicore.theme.BunkoMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val SkeletonLineShape = BunkoShapes.Badge

@Composable
fun SkeletonHost(
    modifier: Modifier = Modifier,
    fadeOut: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val colors = remember(highlight) { listOf(Color.Transparent, highlight, Color.Transparent) }
    val progress = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(BunkoMotion.SKELETON_SWEEP_MS, delayMillis = BunkoMotion.SKELETON_PAUSE_MS, easing = LinearEasing),
        ),
        label = "skeleton-sweep",
    )
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(BunkoMotion.SKELETON_REVEAL_MS, delayMillis = BunkoMotion.SKELETON_REVEAL_DELAY_MS))
    }

    Box(
        modifier
            .clipToBounds()
            .graphicsLayer {
                alpha = reveal.value
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithCache {
                val band = size.width * 0.5f
                val travel = size.width + band * 2
                val sweep = Brush.linearGradient(colors, Offset(-band * 2, 0f), Offset(0f, band * 0.4f))
                val fade = if (fadeOut) Brush.verticalGradient(FadeStops) else null
                onDrawWithContent {
                    drawContent()
                    val x = travel * progress.value
                    translate(left = x) {
                        drawRect(sweep, topLeft = Offset(-x, 0f), size = size, blendMode = BlendMode.SrcAtop)
                    }
                    if (fade != null) drawRect(fade, blendMode = BlendMode.DstIn)
                }
            },
        content = content,
    )
}

private val FadeStops = listOf(Color.Black, Color.Black, Color.Transparent)

@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = SkeletonLineShape,
) {
    Spacer(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape))
}

@Composable
fun SkeletonTextLine(
    modifier: Modifier = Modifier,
    fraction: Float = 1f,
    height: Dp = 12.dp,
) {
    SkeletonBlock(modifier.fillMaxWidth(fraction).height(height))
}

@Composable
fun SkeletonListRow(
    coverHeight: Dp,
    lines: Int,
    modifier: Modifier = Modifier,
    coverShape: Shape = BunkoShapes.Cover,
    coverAspectRatio: Float = mangaAspectRatio,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBlock(Modifier.height(coverHeight).aspectRatio(coverAspectRatio), coverShape)
        Column(
            Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(lines) { line ->
                SkeletonTextLine(fraction = SkeletonLineWidths[line % SkeletonLineWidths.size])
            }
        }
    }
}

@Composable
fun SkeletonList(
    coverHeight: Dp,
    lines: Int,
    modifier: Modifier = Modifier,
    rows: Int = 12,
    coverAspectRatio: Float = mangaAspectRatio,
    coverShape: Shape = BunkoShapes.Cover,
) {
    SkeletonHost(modifier.fillMaxSize()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            repeat(rows) { SkeletonListRow(coverHeight, lines, coverAspectRatio = coverAspectRatio, coverShape = coverShape) }
        }
    }
}

private val SkeletonLineWidths = floatArrayOf(0.7f, 0.45f, 0.3f)
