package com.roto.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ProgressLineTest {
    @Test
    fun `three of eight steps in 61 seconds leaves 1 minute 42`() {
        assertEquals("Rendering 3 of 8, ~1:42 left", ProgressLine.format("Rendering", 3, 8, 61.seconds))
    }

    @Test
    fun `under three steps shows only the count`() {
        assertEquals("Rendering 2 of 8", ProgressLine.format("Rendering", 2, 8, 40.seconds))
        assertEquals("Rendering 0 of 8", ProgressLine.format("Rendering", 0, 8, 0.seconds))
    }

    @Test
    fun `an unknown length shows Working`() {
        assertEquals("Working…", ProgressLine.format("Rendering", 5, null, 10.seconds))
        assertEquals("Working…", ProgressLine.format("Rendering", 0, 0, 10.seconds))
    }

    @Test
    fun `over one hour the time is h mm ss`() {
        assertEquals("Rendering 3 of 8, ~2:00:00 left", ProgressLine.format("Rendering", 3, 8, 72.minutes))
    }

    @Test
    fun `a finished task shows only the count`() {
        assertEquals("Rendering 8 of 8", ProgressLine.format("Rendering", 8, 8, 100.seconds))
    }
}
