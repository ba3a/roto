package com.roto.app

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyTableTest {
    @Test
    fun `plain keys map as the table says`() {
        assertEquals(KeyAction.Cancel, KeyTable.action(Key.Escape, command = false))
        assertEquals(KeyAction.Confirm, KeyTable.action(Key.Enter, command = false))
        assertEquals(KeyAction.PlayPause, KeyTable.action(Key.Spacebar, command = false))
        assertEquals(KeyAction.Previous, KeyTable.action(Key.DirectionLeft, command = false))
        assertEquals(KeyAction.Next, KeyTable.action(Key.DirectionRight, command = false))
    }

    @Test
    fun `command keys map as the table says`() {
        assertEquals(KeyAction.Undo, KeyTable.action(Key.Z, command = true))
        assertEquals(KeyAction.Redo, KeyTable.action(Key.Y, command = true))
        assertEquals(KeyAction.Open, KeyTable.action(Key.O, command = true))
    }

    @Test
    fun `a letter alone and a plain key with the command held map to nothing`() {
        assertNull(KeyTable.action(Key.Z, command = false))
        assertNull(KeyTable.action(Key.Escape, command = true))
        assertNull(KeyTable.action(Key.F1, command = false))
    }

    @Test
    fun `the topmost handler answers and a removed one does not`() {
        val bindings = KeyBindings()
        val log = mutableListOf<String>()
        bindings.register(KeyAction.Undo) { log += "below" }
        val removeTop = bindings.register(KeyAction.Undo) { log += "top" }
        assertTrue(bindings.dispatch(KeyAction.Undo))
        removeTop()
        assertTrue(bindings.dispatch(KeyAction.Undo))
        assertFalse(bindings.dispatch(KeyAction.Redo))
        assertEquals(listOf("top", "below"), log)
    }
}
