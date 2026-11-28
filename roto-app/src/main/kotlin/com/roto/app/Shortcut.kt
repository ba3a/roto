package com.roto.app

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyShortcut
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

    /** The menu accelerator for [key] with the command modifier. */
    fun of(key: Key): KeyShortcut = accelerator(key, mac)

    /** The accelerator of the menu's exit item: Cmd+Q on macOS, none elsewhere. */
    val quit: KeyShortcut? = quit(mac)

    /** The menu accelerator for [key] with the command modifier of macOS when [mac], else of the rest. */
    fun accelerator(key: Key, mac: Boolean): KeyShortcut =
        if (mac) KeyShortcut(key, meta = true) else KeyShortcut(key, ctrl = true)

    /** The exit item's accelerator: Cmd+Q when [mac], none elsewhere. */
    fun quit(mac: Boolean): KeyShortcut? = if (mac) accelerator(Key.Q, mac = true) else null

    /** The command key's name as a menu or tooltip shows it. */
    val label: String = if (mac) "Cmd" else "Ctrl"
}
