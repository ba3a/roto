package com.roto.app

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed

/**
 * The command modifier: Ctrl everywhere but macOS, where it is Cmd. The one place a key or pointer
 * modifier is read, so no screen has to know which system it runs on.
 */
object Shortcut {

    /** Whether [osName] (the `os.name` property) names macOS. */
    fun isMac(osName: String): Boolean = osName.startsWith("Mac", ignoreCase = true)

    private val mac = isMac(System.getProperty("os.name").orEmpty())

    /** Whether the command modifier is held in [modifiers] (a pointer event's). */
    fun isCommand(modifiers: PointerKeyboardModifiers): Boolean =
        if (mac) modifiers.isMetaPressed else modifiers.isCtrlPressed

    /** Whether the command modifier is held in [event]. */
    fun isCommand(event: KeyEvent): Boolean = if (mac) event.isMetaPressed else event.isCtrlPressed

    /** The command key's name as a menu or tooltip shows it. */
    val label: String = if (mac) "Cmd" else "Ctrl"
}
