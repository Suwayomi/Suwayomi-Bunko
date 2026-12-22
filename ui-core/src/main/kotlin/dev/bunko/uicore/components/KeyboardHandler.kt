package dev.bunko.uicore.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalFocusManager

fun Modifier.keyboardHandler(
    singleLine: Boolean = false,
    enterAction: ((FocusManager) -> Unit)? = null,
    action: (FocusManager) -> Unit = { it.moveFocus(FocusDirection.Down) },
): Modifier = this then KeyboardHandlerElement(singleLine, enterAction, action)

private data class KeyboardHandlerElement(
    val singleLine: Boolean,
    val enterAction: ((FocusManager) -> Unit)?,
    val action: (FocusManager) -> Unit,
) : ModifierNodeElement<KeyboardHandlerNode>() {
    override fun create() = KeyboardHandlerNode(singleLine, enterAction, action)

    override fun update(node: KeyboardHandlerNode) {
        node.singleLine = singleLine
        node.enterAction = enterAction
        node.action = action
    }
}

private class KeyboardHandlerNode(
    var singleLine: Boolean,
    var enterAction: ((FocusManager) -> Unit)?,
    var action: (FocusManager) -> Unit,
) : Modifier.Node(),
    KeyInputModifierNode,
    CompositionLocalConsumerModifierNode {
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val focusManager = currentValueOf(LocalFocusManager)
        return when {
            singleLine && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                enterAction?.invoke(focusManager) ?: action(focusManager)
                true
            }

            event.key == Key.Tab -> {
                action(focusManager)
                true
            }

            else -> false
        }
    }

    override fun onKeyEvent(event: KeyEvent) = false
}
