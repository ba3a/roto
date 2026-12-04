package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ApngEncoderTest {

    private val red = Argb.of(200, 0, 0)
    private val unscaled = AnimationOptions(format = AnimationFormat.APNG, scale = 1)

    private class Chunk(val type: String, val data: ByteArray) {
        fun int(at: Int): Int = (0 until 4).fold(0) { value, i -> (value shl 8) or (data[at + i].toInt() and 0xFF) }

        fun short(at: Int): Int = ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)
    }

    /** Walks the chunks of a PNG, checking the signature and every CRC. */
    private fun chunks(bytes: ByteArray): List<Chunk> {
        assertContentEquals(signature, bytes.copyOfRange(0, 8))
        val found = mutableListOf<Chunk>()
        var at = 8
        while (at < bytes.size) {
            val length = Chunk("", bytes.copyOfRange(at, at + 4)).int(0)
            val typed = bytes.copyOfRange(at + 4, at + 8 + length)
            val crc = Chunk("", bytes.copyOfRange(at + 8 + length, at + 12 + length)).int(0)
            val type = String(typed, 0, 4, Charsets.US_ASCII)
            assertEquals(CRC32().apply { update(typed) }.value.toInt(), crc, "CRC of $type at $at")
            found += Chunk(type, typed.copyOfRange(4, typed.size))
            at += 12 + length
        }
        return found
    }

    private val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private fun plainPng(header: ByteArray, imageData: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.write(signature)
        listOf("IHDR" to header, "IDAT" to imageData, "IEND" to ByteArray(0)).forEach { (type, data) ->
            val typed = type.toByteArray(Charsets.US_ASCII) + data
            out.writeInt(data.size)
            out.write(typed)
            out.writeInt(CRC32().apply { update(typed) }.value.toInt())
        }
        return bytes.toByteArray()
    }

    /** The pictures of the animation, each rebuilt as a plain PNG from its image data. */
    private fun pictures(bytes: ByteArray): List<Raster> {
        val all = chunks(bytes)
        val header = all.first().data
        val images = mutableListOf<ByteArrayOutputStream>()
        all.forEach { chunk ->
            when (chunk.type) {
                "fcTL" -> images += ByteArrayOutputStream()
                "IDAT" -> images.last().write(chunk.data)
                "fdAT" -> images.last().write(chunk.data, 4, chunk.data.size - 4)
            }
        }
        return images.map { PngCodec.read(plainPng(header, it.toByteArray()).inputStream()) }
    }

    private fun frames(vararg images: Raster, loop: Boolean = true, durations: List<Int> = images.map { 100 }) =
        ExportFrames("walk_down", loop, images.zip(durations) { image, ms -> ExportFrame(image, ms) })

    private fun solid(colour: Int) = Raster.of(3, 2) { _, _ -> colour }

    /** A fixed pseudo-random picture, too varied to compress into one image data chunk. */
    private fun noise(seed: Int): Raster {
        var state = seed
        return Raster.of(160, 120) { _, _ ->
            state = state * 1103515245 + 12345
            val high = state ushr 16
            state = state * 1103515245 + 12345
            (high shl 16) or (state ushr 16)
        }
    }

    private fun encode(frames: ExportFrames, options: AnimationOptions = unscaled) =
        ApngEncoder().encode(frames, options)

    private fun List<Chunk>.sequenceNumbers() = filter { it.type == "fcTL" || it.type == "fdAT" }.map { it.int(0) }

    @Test
    fun `chunks come in order with one shared sequence`() {
        val all = chunks(encode(frames(solid(red), solid(Argb.TRANSPARENT), solid(red))))

        assertEquals(
            listOf("IHDR", "acTL", "fcTL", "IDAT", "fcTL", "fdAT", "fcTL", "fdAT", "IEND"),
            all.map { it.type },
        )
        assertEquals(listOf(0, 1, 2, 3, 4), all.sequenceNumbers())
        assertEquals(3, all[1].int(0))
    }

    @Test
    fun `frames split over several image data chunks keep one sequence`() {
        val sources = listOf(noise(1), noise(2))
        val bytes = encode(frames(*sources.toTypedArray()))
        val all = chunks(bytes)
        val types = all.map { it.type }

        assertTrue(types.count { it == "IDAT" } > 1, "$types")
        assertTrue(types.count { it == "fdAT" } > 1, "$types")
        assertTrue(types.lastIndexOf("IDAT") < types.lastIndexOf("fcTL"), "$types")
        assertEquals(all.sequenceNumbers().indices.toList(), all.sequenceNumbers())
        assertEquals(sources, pictures(bytes))
    }

    @Test
    fun `every frame holds its prepared pixels`() {
        val source = frames(solid(red), solid(Argb.of(0, 200, 0, 90)))
        val options = AnimationOptions(format = AnimationFormat.APNG, scale = 3, background = red)

        assertEquals(
            ExportPreparation.prepare(source, options).frames.map { it.image },
            pictures(encode(source, options)),
        )
    }

    @Test
    fun `a loop plays forever and anything else once`() {
        fun plays(loop: Boolean) = chunks(encode(frames(solid(red), loop = loop))).single { it.type == "acTL" }.int(4)

        assertEquals(0, plays(loop = true))
        assertEquals(1, plays(loop = false))
    }

    @Test
    fun `every frame control covers the canvas for exactly its duration`() {
        val source = frames(solid(red), solid(red), solid(red), durations = listOf(33, 1, 65_535))
        val controls = chunks(encode(source, AnimationOptions(format = AnimationFormat.APNG, scale = 2)))
            .filter { it.type == "fcTL" }

        assertEquals(listOf(33, 1, 65_535), controls.map { it.short(20) })
        controls.forEach { control ->
            assertEquals(26, control.data.size)
            assertEquals(listOf(6, 4, 0, 0), listOf(4, 8, 12, 16).map { control.int(it) })
            assertEquals(1000, control.short(22))
            assertEquals(1, control.data[24].toInt(), "dispose to background")
            assertEquals(0, control.data[25].toInt(), "blend source")
        }
    }

    @Test
    fun `a duration beyond 16 bits is refused`() {
        val refused = assertFailsWith<IllegalArgumentException> {
            encode(frames(solid(red), durations = listOf(65_536)))
        }

        assertTrue("65535" in refused.message.orEmpty() && "65536" in refused.message.orEmpty(), refused.message)
    }

    @Test
    fun `a reader without APNG sees frame 0`() {
        val first = Raster.of(4, 3) { x, y -> if (x == y) red else Argb.TRANSPARENT }
        val second = Raster.of(4, 3) { _, _ -> red }

        assertEquals(first, PngCodec.read(encode(frames(first, second)).inputStream()))
    }

    @Test
    fun `two encodes of the same input are byte-identical`() {
        val source = frames(noise(5), noise(6), loop = false)

        assertContentEquals(encode(source), encode(source))
    }
}
