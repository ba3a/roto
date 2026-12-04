package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.Raster
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportPreparationTest {

    private val background = Argb.of(9, 8, 7)
    private val pixels = intArrayOf(
        Argb.TRANSPARENT,
        Argb.of(200, 0, 0, 127),
        Argb.of(0, 200, 0, 128),
        Argb.of(0, 0, 200),
    )
    private val source = Raster.fromArgbArray(4, 1, pixels)
    private val frames = ExportFrames("walk_down", loop = false, frames = listOf(ExportFrame(source, 70)))

    @Test
    fun `a background replaces pixels under half alpha and makes the others opaque, then scales`() {
        val prepared = ExportPreparation.prepare(frames, AnimationOptions(scale = 2, background = background))

        val expected = intArrayOf(background, background, Argb.of(0, 200, 0), Argb.of(0, 0, 200))
        assertEquals(Raster.of(8, 2) { x, _ -> expected[x / 2] }, prepared.frames.single().image)
    }

    @Test
    fun `without a background the pixels are only scaled`() {
        val prepared = ExportPreparation.prepare(frames, AnimationOptions(scale = 2))

        assertEquals(Raster.of(8, 2) { x, _ -> pixels[x / 2] }, prepared.frames.single().image)
    }

    @Test
    fun `name, loop and durations are kept and the input is unchanged`() {
        val prepared = ExportPreparation.prepare(frames, AnimationOptions(background = background))

        assertEquals("walk_down", prepared.name)
        assertEquals(false, prepared.loop)
        assertEquals(70, prepared.frames.single().durationMs)
        assertEquals(Raster.fromArgbArray(4, 1, pixels), source)
    }
}
