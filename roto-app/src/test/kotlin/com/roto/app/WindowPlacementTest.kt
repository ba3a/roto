package com.roto.app

import com.roto.core.settings.WindowSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowPlacementTest {
    private val primary = ScreenBounds(0, 0, 1920, 1080)
    private val second = ScreenBounds(1920, 0, 1920, 1080)

    @Test
    fun `first run uses the default size centred on the primary screen`() {
        assertEquals(Placement(410, 180, 1100, 720, false), WindowPlacement.place(null, listOf(primary), primary))
    }

    @Test
    fun `a window on a screen stays where it was`() {
        val saved = WindowSettings(800, 600, 2000, 100, maximised = true)
        val placed = WindowPlacement.place(saved, listOf(primary, second), primary)
        assertEquals(Placement(2000, 100, 800, 600, true), placed)
    }

    @Test
    fun `a window outside every screen moves to the primary screen`() {
        val saved = WindowSettings(800, 600, 5000, 4000)
        assertEquals(Placement(560, 240, 800, 600, false), WindowPlacement.place(saved, listOf(primary), primary))
    }

    @Test
    fun `a window larger than the primary screen shrinks to fit it`() {
        val saved = WindowSettings(3000, 2000, -9000, 0, maximised = true)
        assertEquals(Placement(0, 0, 1920, 1080, true), WindowPlacement.place(saved, listOf(primary), primary))
    }
}
