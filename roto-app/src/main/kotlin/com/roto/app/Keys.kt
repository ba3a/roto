package com.roto.app

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

/** What a key of the app's one keyboard table asks for. F1, the help, is the window's own and is not here. */
enum class KeyAction {
    /** Esc: cancel the dialog, or close the pane. */
    Cancel,

    /** Enter: the forward button of a dialog. */
    Confirm,

    /** Space: play or pause a player. */
    PlayPause,

    /** Left: the previous frame. */
    Previous,

    /** Right: the next frame. */
    Next,

    /** Ctrl+Z: take back the last step of the screen's history. */
    Undo,

    /** Ctrl+Y: bring back what an undo took. */
    Redo,

    /** Ctrl+O: open the screen's file or folder picker. */
    Open,
}

/** The one keyboard table: which key is which [KeyAction]. */
object KeyTable {
    /** The action of [key] with the command modifier held or not, or null when the table has none. */
    fun action(key: Key, command: Boolean): KeyAction? = if (command) {
        when (key) {
            Key.Z -> KeyAction.Undo
            Key.Y -> KeyAction.Redo
            Key.O -> KeyAction.Open
            else -> null
        }
    } else {
        when (key) {
            Key.Escape -> KeyAction.Cancel
            Key.Enter, Key.NumPadEnter -> KeyAction.Confirm
            Key.Spacebar -> KeyAction.PlayPause
            Key.DirectionLeft -> KeyAction.Previous
            Key.DirectionRight -> KeyAction.Next
            else -> null
        }
    }

    /** The action a key press [event] asks for; null for a release or a key outside the table. */
    fun action(event: KeyEvent): KeyAction? =
        if (event.type == KeyEventType.KeyDown) action(event.key, Shortcut.isCommand(event)) else null
}

/**
 * The handlers the screens on show have registered for the table's keys. The one registered last, which
 * is the one drawn on top, answers a key.
 */
class KeyBindings {
    private class Entry(val action: KeyAction, val run: () -> Unit)

    private val entries = mutableListOf<Entry>()

    /** Registers [run] for [action] and returns the call that removes it again. */
    fun register(action: KeyAction, run: () -> Unit): () -> Unit {
        val entry = Entry(action, run)
        entries += entry
        return { entries -= entry }
    }

    /** Runs the topmost handler of [action]; false when there is none. */
    fun dispatch(action: KeyAction): Boolean {
        val entry = entries.lastOrNull { it.action == action } ?: return false
        entry.run()
        return true
    }
}

/** The bindings of the window the screens are in. */
val LocalKeyBindings = compositionLocalOf { KeyBindings() }

/** While this is composed and [enabled], the key of [action] runs [run]. */
@Composable
internal fun KeyHandler(action: KeyAction, enabled: Boolean = true, run: () -> Unit) {
    val bindings = LocalKeyBindings.current
    val current = rememberUpdatedState(run)
    DisposableEffect(bindings, action, enabled) {
        val remove = if (enabled) bindings.register(action) { current.value() } else null
        onDispose { remove?.invoke() }
    }
}

/**
 * A dialog's Enter: takes the focus, so the key reaches the dialog, and runs [onConfirm] when Enter
 * is pressed and no control took it. Esc is the dialog's own.
 */
@Composable
internal fun Modifier.confirmsOnEnter(onConfirm: () -> Unit): Modifier {
    val focus = remember { FocusRequester() }
    val current = rememberUpdatedState(onConfirm)
    LaunchedEffect(focus) { runCatching { focus.requestFocus() } }
    return onKeyEvent { event ->
        val confirm = KeyTable.action(event) == KeyAction.Confirm
        if (confirm) current.value()
        confirm
    }.focusRequester(focus).focusable()
}
