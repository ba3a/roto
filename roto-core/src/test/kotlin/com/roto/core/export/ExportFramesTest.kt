package com.roto.core.export

import com.roto.core.image.Raster
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ExportFramesTest {

    private fun frame(width: Int = 2, height: Int = 3, durationMs: Int = 100) =
        ExportFrame(Raster(width, height), durationMs)

    @Test
    fun `frames of one size with durations of at least 1 ms are accepted`() {
        ExportFrames("walk_down", loop = true, frames = listOf(frame(durationMs = 1), frame()))
    }

    @Test
    fun `no frames are refused`() {
        assertFailsWith<IllegalArgumentException> { ExportFrames("walk_down", loop = true, frames = emptyList()) }
    }

    @Test
    fun `frames of different sizes are refused`() {
        assertFailsWith<IllegalArgumentException> {
            ExportFrames("walk_down", loop = true, frames = listOf(frame(), frame(width = 3)))
        }
        assertFailsWith<IllegalArgumentException> {
            ExportFrames("walk_down", loop = true, frames = listOf(frame(), frame(height = 2)))
        }
    }

    @Test
    fun `a duration under 1 ms is refused`() {
        assertFailsWith<IllegalArgumentException> { frame(durationMs = 0) }
        assertFailsWith<IllegalArgumentException> { frame(durationMs = -5) }
    }
}
