package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.Raster
import com.roto.core.palette.Palette
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GifEncoderTest {

    private val red = Argb.of(200, 0, 0)
    private val green = Argb.of(0, 200, 0)
    private val blue = Argb.of(0, 0, 200)
    private val palette = Palette(listOf(red, green, blue))
    private val unscaled = AnimationOptions(scale = 1)

    private fun frames(vararg images: Raster, loop: Boolean = true, durations: List<Int> = images.map { 100 }) =
        ExportFrames("walk_down", loop, images.zip(durations) { image, ms -> ExportFrame(image, ms) })

    private fun row(vararg pixels: Int) = Raster.fromArgbArray(pixels.size, 1, pixels)

    private fun encode(
        frames: ExportFrames,
        options: AnimationOptions = unscaled,
        with: Palette = palette,
    ): ByteArray = GifEncoder(with).encode(frames, options)

    /** The pixels a viewer shows for a frame: the table's colour, or transparent. */
    private fun GifLayout.pixels(frame: Int): IntArray {
        val shown = frames[frame]
        return IntArray(shown.indices.size) { i ->
            val index = shown.indices[i]
            if (index == shown.transparentIndex) Argb.TRANSPARENT else (0xFF shl 24) or colours[index]
        }
    }

    private fun assertDecodes(source: ExportFrames, options: AnimationOptions, with: Palette = palette) {
        val gif = GifLayout(encode(source, options, with))
        val prepared = ExportPreparation.prepare(source, options)
        assertEquals(prepared.frames.first().image.width, gif.width)
        assertEquals(prepared.frames.first().image.height, gif.height)
        assertEquals(prepared.frames.size, gif.frames.size)
        prepared.frames.forEachIndexed { i, frame ->
            val expected = frame.image.toArgbArray().map { pixel ->
                if (Argb.alpha(pixel) < 128) Argb.TRANSPARENT else pixel or (0xFF shl 24)
            }
            assertContentEquals(expected.toIntArray(), gif.pixels(i), "frame $i")
        }
    }

    /** A fixed pseudo-random picture: no two runs of indices repeat often enough to spare the code table. */
    private fun noise(width: Int, height: Int, colours: List<Int>, seed: Int): Raster {
        var state = seed
        return Raster.of(width, height) { _, _ ->
            state = state * 1103515245 + 12345
            colours[(state ushr 16) % colours.size]
        }
    }

    @Test
    fun `the frames decode back to the prepared pixels`() {
        val first = row(red, green, Argb.TRANSPARENT, blue)
        val second = row(Argb.of(200, 0, 0, 127), Argb.of(0, 200, 0, 128), blue, blue)

        assertDecodes(frames(first, second), unscaled)
        assertDecodes(frames(first, second), AnimationOptions(scale = 3))
        assertDecodes(frames(first, second), AnimationOptions(scale = 2, background = green))
    }

    @Test
    fun `a large varied frame decodes past a code table reset`() {
        val colours = List(255) { Argb.of(it, 255 - it, it / 2) }
        val large = Palette(colours)
        val source = frames(noise(200, 150, colours + Argb.TRANSPARENT, seed = 7))

        assertDecodes(source, unscaled, large)
        assertTrue(GifLayout(encode(source, with = large)).frames.single().clearCodes > 2)
    }

    @Test
    fun `every length decodes, wherever the end code falls among the code widths`() {
        for (width in 1..700) {
            assertDecodes(frames(noise(width, 1, listOf(red, green, blue), seed = 3)), unscaled)
        }
    }

    @Test
    fun `long runs of one colour decode`() {
        assertDecodes(frames(Raster.of(300, 100) { _, _ -> red }), unscaled)
    }

    @Test
    fun `without a background entry 0 is transparent and the palette follows it`() {
        val gif = GifLayout(encode(frames(row(blue, Argb.TRANSPARENT))))

        assertEquals(listOf(0, 0xC80000, 0x00C800, 0x0000C8), gif.colours)
        assertEquals(0, gif.frames.single().transparentIndex)
        assertContentEquals(intArrayOf(3, 0), gif.frames.single().indices)
    }

    @Test
    fun `with a background the table is the palette, padded, and nothing is transparent`() {
        val gif = GifLayout(encode(frames(row(blue, Argb.TRANSPARENT)), AnimationOptions(scale = 1, background = red)))

        assertEquals(listOf(0xC80000, 0x00C800, 0x0000C8, 0), gif.colours)
        assertNull(gif.frames.single().transparentIndex)
        assertContentEquals(intArrayOf(2, 0), gif.frames.single().indices)
    }

    @Test
    fun `colours the palette lacks are appended in order of first appearance`() {
        val white = Argb.of(255, 255, 255)
        val grey = Argb.of(9, 9, 9)
        val gif = GifLayout(encode(frames(row(white, red), row(grey, white))))

        assertEquals(listOf(0, 0xC80000, 0x00C800, 0x0000C8, 0xFFFFFF, 0x090909, 0, 0), gif.colours)
        assertContentEquals(intArrayOf(4, 1), gif.frames[0].indices)
        assertContentEquals(intArrayOf(5, 4), gif.frames[1].indices)
    }

    @Test
    fun `a table of 256 entries is accepted and one more is refused`() {
        val full = Palette(List(255) { Argb.of(it, 0, 0) })
        val extra = Argb.of(0, 1, 0)

        assertEquals(256, GifLayout(encode(frames(row(full.colors.last())), with = full)).colours.size)
        val refused = assertFailsWith<IllegalArgumentException> { encode(frames(row(extra)), with = full) }
        assertTrue("256" in refused.message.orEmpty(), refused.message)
        assertDecodes(frames(row(extra)), AnimationOptions(scale = 1, background = extra), full)
    }

    @Test
    fun `delays are rounded on cumulative time`() {
        val image = row(red)
        fun delays(vararg durations: Int) = GifLayout(
            encode(frames(*Array(durations.size) { image }, durations = durations.toList())),
        ).frames.map { it.delay }

        assertEquals(listOf(3, 4, 3), delays(33, 33, 34))
        assertEquals(listOf(1, 0, 1), delays(5, 5, 5))
    }

    @Test
    fun `a delay too long for the format is refused`() {
        assertFailsWith<IllegalArgumentException> { encode(frames(row(red), durations = listOf(655_355))) }
    }

    @Test
    fun `every frame restores to background`() {
        val gif = GifLayout(encode(frames(row(red), row(green))))

        assertEquals(listOf(2, 2), gif.frames.map { it.disposal })
    }

    @Test
    fun `only a loop carries the loop extension, with count 0`() {
        assertEquals(0, GifLayout(encode(frames(row(red), loop = true))).loopCount)
        assertNull(GifLayout(encode(frames(row(red), loop = false))).loopCount)
    }

    @Test
    fun `two encodes of the same input are byte-identical`() {
        val source = frames(noise(120, 90, listOf(red, green, blue, Argb.TRANSPARENT), seed = 11), loop = false)

        assertContentEquals(encode(source, AnimationOptions()), encode(source, AnimationOptions()))
    }

    @Test
    fun `a frame under 20 ms is reported`() {
        assertFalse(GifEncoder.hasShortFrames(frames(row(red), durations = listOf(20))))
        assertTrue(GifEncoder.hasShortFrames(frames(row(red), row(red), durations = listOf(100, 19))))
    }
}
