package com.roto.core.export

import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32

private const val INT_BYTES = 4
private const val TYPE_LENGTH = 4
private const val ANIMATION_CONTROL_SIZE = 8
private const val FRAME_CONTROL_SIZE = 26
private const val MAX_DELAY_MS = 0xFFFF
private const val MS_PER_SECOND = 1000
private const val PLAY_FOREVER = 0
private const val PLAY_ONCE = 1
private const val DISPOSE_TO_BACKGROUND: Byte = 1
private const val BLEND_SOURCE: Byte = 0

private const val HEADER = "IHDR"
private const val ANIMATION_CONTROL = "acTL"
private const val FRAME_CONTROL = "fcTL"
private const val IMAGE_DATA = "IDAT"
private const val FRAME_DATA = "fdAT"
private const val END = "IEND"

private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/**
 * Writes an animated PNG: [PngCodec] encodes each frame, and this assembles their chunks. Frame 0 keeps
 * its `IDAT` chunks, so a reader without APNG shows it. Every frame is the full canvas, replaces what was
 * there and is cleared before the next. A delay is the duration over 1000, so it is exact.
 *
 * A duration over 65535 ms does not fit the format's 16 bits and is refused with an
 * [IllegalArgumentException].
 */
class ApngEncoder : AnimationEncoder {

    override fun encode(frames: ExportFrames, options: AnimationOptions): ByteArray {
        frames.frames.forEach { frame ->
            require(frame.durationMs <= MAX_DELAY_MS) {
                "An APNG frame lasts at most $MAX_DELAY_MS ms, one of ${frames.name} lasts ${frame.durationMs}"
            }
        }
        val prepared = ExportPreparation.prepare(frames, options)
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        var sequence = 0
        out.write(SIGNATURE)
        prepared.frames.forEachIndexed { i, frame ->
            val png = chunks(frame.image)
            if (i == 0) {
                out.writeChunk(HEADER, png.first { it.type == HEADER }.data)
                out.writeChunk(ANIMATION_CONTROL, animationControl(prepared))
            }
            out.writeChunk(FRAME_CONTROL, frameControl(sequence++, frame))
            png.filter { it.type == IMAGE_DATA }.forEach { chunk ->
                if (i == 0) {
                    out.writeChunk(IMAGE_DATA, chunk.data)
                } else {
                    out.writeChunk(FRAME_DATA, numbered(sequence++, chunk.data))
                }
            }
        }
        out.writeChunk(END, ByteArray(0))
        return bytes.toByteArray()
    }

    private class Chunk(val type: String, val data: ByteArray)

    /** The chunks of [image] as a still PNG. */
    private fun chunks(image: Raster): List<Chunk> {
        val png = ByteArrayOutputStream().also { PngCodec.write(image, it) }.toByteArray()
        val buffer = ByteBuffer.wrap(png, SIGNATURE.size, png.size - SIGNATURE.size)
        val found = mutableListOf<Chunk>()
        while (buffer.hasRemaining()) {
            val length = buffer.getInt()
            val type = ByteArray(TYPE_LENGTH).also { buffer.get(it) }
            val data = ByteArray(length).also { buffer.get(it) }
            buffer.getInt() // CRC: written anew with the chunk
            found += Chunk(String(type, Charsets.US_ASCII), data)
        }
        return found
    }

    private fun animationControl(frames: ExportFrames): ByteArray =
        ByteBuffer.allocate(ANIMATION_CONTROL_SIZE)
            .putInt(frames.frames.size)
            .putInt(if (frames.loop) PLAY_FOREVER else PLAY_ONCE)
            .array()

    private fun frameControl(sequence: Int, frame: ExportFrame): ByteArray =
        ByteBuffer.allocate(FRAME_CONTROL_SIZE)
            .putInt(sequence)
            .putInt(frame.image.width)
            .putInt(frame.image.height)
            .putInt(0) // left
            .putInt(0) // top
            .putShort(frame.durationMs.toShort())
            .putShort(MS_PER_SECOND.toShort())
            .put(DISPOSE_TO_BACKGROUND)
            .put(BLEND_SOURCE)
            .array()

    private fun numbered(sequence: Int, data: ByteArray): ByteArray =
        ByteBuffer.allocate(INT_BYTES + data.size).putInt(sequence).put(data).array()

    private fun DataOutputStream.writeChunk(type: String, data: ByteArray) {
        val name = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32()
        crc.update(name)
        crc.update(data)
        writeInt(data.size)
        write(name)
        write(data)
        writeInt(crc.value.toInt())
    }
}
