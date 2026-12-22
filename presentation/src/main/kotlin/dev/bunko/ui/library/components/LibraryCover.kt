/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.library.components

import dev.bunko.uicore.theme.BunkoShapes
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bunko.uicore.components.bottomBars
import dev.bunko.uicore.components.pressScale

val LibraryCoverShape = BunkoShapes.Cover

val LibraryGridPadding: Dp = 12.dp
val LibraryGridSpacing: Dp = 8.dp

@Composable
fun libraryGridContentPadding(): PaddingValues {
    val insets = WindowInsets.bottomBars
        .asPaddingValues()
    return PaddingValues(
        start = LibraryGridPadding,
        top = LibraryGridPadding,
        end = LibraryGridPadding,
        bottom = insets.calculateBottomPadding() + LibraryGridPadding,
    )
}

@Composable
fun Modifier.libraryCoverFrame(selected: Boolean = false): Modifier {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    return clip(LibraryCoverShape)
        .then(CoverTintElement(if (selected) primary.copy(alpha = 0.3f) else Color.Transparent))
        .border(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) primary else outline.copy(alpha = 0.5f),
            shape = LibraryCoverShape,
        )
}

private data class CoverTintElement(
    val tint: Color,
) : ModifierNodeElement<CoverTintNode>() {
    override fun create() = CoverTintNode(tint)

    override fun update(node: CoverTintNode) {
        node.tint = tint
        node.invalidateDraw()
    }
}

private class CoverTintNode(
    var tint: Color,
) : Modifier.Node(),
    DrawModifierNode {
    override fun ContentDrawScope.draw() {
        drawContent()
        if (tint.alpha > 0f) drawRect(tint)
    }
}

@Composable
fun Modifier.libraryMangaClickable(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    clipShape: Shape? = null,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return pressScale(interactionSource)
        .then(if (clipShape != null) Modifier.clip(clipShape) else Modifier)
        .combinedClickable(
            interactionSource = interactionSource,
            indication = ripple(),
            onClick = onClick,
            onLongClick = onLongClick,
        )
}
