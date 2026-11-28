package com.roto.app

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShortcutAcceleratorTest {

    @Test
    fun `off macOS an accelerator uses ctrl and exit has none`() {
        assertEquals(KeyShortcut(Key.N, ctrl = true), Shortcut.accelerator(Key.N, mac = false))
        assertNull(Shortcut.quit(mac = false))
    }

    @Test
    fun `on macOS an accelerator uses meta and exit is Cmd Q`() {
        assertEquals(KeyShortcut(Key.N, meta = true), Shortcut.accelerator(Key.N, mac = true))
        assertEquals(KeyShortcut(Key.Comma, meta = true), Shortcut.accelerator(Key.Comma, mac = true))
        assertEquals(KeyShortcut(Key.Q, meta = true), Shortcut.quit(mac = true))
    }
}
