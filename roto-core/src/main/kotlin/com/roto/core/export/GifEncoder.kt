package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.Raster
import com.roto.core.palette.Palette
import java.io.ByteArrayOutputStream

private const val OPAQUE_FROM = 128
private const val MAX_ENTRIES = 256
private const val SHORT_FRAME_MS = 20
private const val MS_PER_UNIT = 10L
private const val MAX_DELAY_UNITS = 0xFFFFL
private const val MIN_CODE_SIZE = 2

private const val BYTE_BITS = 8
private const val BYTE_MASK = 0xFF
private const val MAX_SUB_BLOCK = 255
private const val BLOCK_END = 0

private const val SIGNATURE = "GIF89a"
private const val GLOBAL_TABLE_FLAG = 0x80
private const val COLOUR_RESOLUTION = 0x70
private const val EXTENSION = 0x21
private const val APPLICATION_LABEL = 0xFF
private const val LOOP_APPLICATION = "NETSCAPE2.0"
private const val LOOP_BLOCK_SIZE = 3
private const val LOOP_BLOCK_ID = 1
private const val LOOP_FOREVER = 0
private const val GRAPHIC_CONTROL_LABEL = 0xF9
private const val GRAPHIC_CONTROL_SIZE = 4
private const val RESTORE_TO_BACKGROUND = 2 shl 2
private const val TRANSPARENT_FLAG = 1
private const val IMAGE_SEPARATOR = 0x2C
private const val TRAILER = 0x3B

/**
 * Writes an animated GIF, byte for byte from its input. The global colour table is [palette], after a
 * transparent entry 0 when there is no background; opaque colours the frames hold beyond it follow in
 * order of first appearance. Nothing is quantised or dithered. A pixel with alpha under 128 is
 * transparent. Every frame is the full canvas and is cleared before the next. Delays are 10 ms units,
 * rounded on cumulative time so that the total length stays exact.
 *
 * More than 256 colour table entries, or a delay beyond the format's 16 bits, is refused with an
 * [IllegalArgumentException].
 *
 * @property palette the project palette
 */
class GifEncoder(private val palette: Palette) : AnimationEncoder {

    override fun encode(frames: ExportFrames, options: AnimationOptions): ByteArray {
        val prepared = ExportPreparation.prepare(frames, options)
        val table = ColourTable(palette, transparent = options.background == null, name = frames.name)
        val images = prepared.frames.map { table.indices(it.image) }
        val delays = delays(prepared)
        val canvas = prepared.frames.first().image
        val out = ByteArrayOutputStream()
        writeScreen(out, canvas.width, canvas.height, table)
        if (prepared.loop) writeLoop(out)
        images.forEachIndexed { i, indices ->
            writeControl(out, delays[i], table.transparentIndex)
            writeImage(out, canvas.width, canvas.height, indices, table.bits)
        }
        out.write(TRAILER)
        return out.toByteArray()
    }

    private fun delays(frames: ExportFrames): List<Int> {
        var totalMs = 0L
        var written = 0L
        return frames.frames.map { frame ->
            totalMs += frame.durationMs
            val end = (totalMs + MS_PER_UNIT / 2) / MS_PER_UNIT
            val delay = end - written
            require(delay <= MAX_DELAY_UNITS) {
                "A GIF frame lasts at most ${MAX_DELAY_UNITS * MS_PER_UNIT} ms, " +
                    "one of ${frames.name} lasts ${frame.durationMs}"
            }
            written = end
            delay.toInt()
        }
    }

    private fun writeScreen(out: ByteArrayOutputStream, width: Int, height: Int, table: ColourTable) {
        out.writeAscii(SIGNATURE)
        out.writeShort(width)
        out.writeShort(height)
        out.write(GLOBAL_TABLE_FLAG or COLOUR_RESOLUTION or (table.bits - 1))
        out.write(0) // background colour index
        out.write(0) // pixel aspect ratio: not given
        for (i in 0 until (1 shl table.bits)) {
            val colour = table.entries.getOrElse(i) { Argb.TRANSPARENT }
            out.write(Argb.red(colour))
            out.write(Argb.green(colour))
            out.write(Argb.blue(colour))
        }
    }

    private fun writeLoop(out: ByteArrayOutputStream) {
        out.write(EXTENSION)
        out.write(APPLICATION_LABEL)
        out.write(LOOP_APPLICATION.length)
        out.writeAscii(LOOP_APPLICATION)
        out.write(LOOP_BLOCK_SIZE)
        out.write(LOOP_BLOCK_ID)
        out.writeShort(LOOP_FOREVER)
        out.write(BLOCK_END)
    }

    private fun writeControl(out: ByteArrayOutputStream, delay: Int, transparentIndex: Int?) {
        out.write(EXTENSION)
        out.write(GRAPHIC_CONTROL_LABEL)
        out.write(GRAPHIC_CONTROL_SIZE)
        out.write(RESTORE_TO_BACKGROUND or if (transparentIndex == null) 0 else TRANSPARENT_FLAG)
        out.writeShort(delay)
        out.write(transparentIndex ?: 0)
        out.write(BLOCK_END)
    }

    private fun writeImage(out: ByteArrayOutputStream, width: Int, height: Int, indices: ByteArray, bits: Int) {
        out.write(IMAGE_SEPARATOR)
        out.writeShort(0) // left
        out.writeShort(0) // top
        out.writeShort(width)
        out.writeShort(height)
        out.write(0) // no local colour table, not interlaced
        val minCodeSize = maxOf(MIN_CODE_SIZE, bits)
        out.write(minCodeSize)
        val data = GifLzw.compress(indices, minCodeSize)
        for (start in data.indices step MAX_SUB_BLOCK) {
            val length = minOf(MAX_SUB_BLOCK, data.size - start)
            out.write(length)
            out.write(data, start, length)
        }
        out.write(BLOCK_END)
    }

    private fun ByteArrayOutputStream.writeShort(value: Int) {
        write(value and BYTE_MASK)
        write(value ushr BYTE_BITS)
    }

    private fun ByteArrayOutputStream.writeAscii(text: String) {
        write(text.toByteArray(Charsets.US_ASCII))
    }

    /** What a GIF cannot show faithfully. */
    companion object {
        /**
         * Whether any of [frames] is shorter than 20 ms, which most browsers show as 100 ms. The encoder
         * writes such a frame as it is; this is for warning the artist.
         */
        fun hasShortFrames(frames: ExportFrames): Boolean = frames.frames.any { it.durationMs < SHORT_FRAME_MS }
    }
}

/** The global colour table, growing by the colours [indices] meets that it does not yet hold. */
private class ColourTable(palette: Palette, transparent: Boolean, private val name: String) {
    val transparentIndex: Int? = if (transparent) 0 else null
    val entries = mutableListOf<Int>()
    private val byColour = HashMap<Int, Int>()

    /** The bits of an index into the table once padded to a power of two, at least 1. */
    val bits: Int
        get() = maxOf(1, Int.SIZE_BITS - (entries.size - 1).countLeadingZeroBits())

    init {
        if (transparent) entries += Argb.TRANSPARENT
        palette.colors.forEach { colour ->
            byColour.putIfAbsent(colour, entries.size)
            entries += colour
        }
    }

    /** The row-major table indices of [image]'s pixels. */
    fun indices(image: Raster): ByteArray {
        val pixels = image.toArgbArray()
        return ByteArray(pixels.size) { indexOf(pixels[it]).toByte() }
    }

    private fun indexOf(pixel: Int): Int {
        if (Argb.alpha(pixel) < OPAQUE_FROM) {
            return checkNotNull(transparentIndex) { "A frame with a background holds a transparent pixel" }
        }
        val colour = Argb.of(Argb.red(pixel), Argb.green(pixel), Argb.blue(pixel))
        return byColour.getOrPut(colour) {
            require(entries.size < MAX_ENTRIES) {
                "$name needs more than $MAX_ENTRIES colours for a GIF: the palette and the colours it lacks"
            }
            entries += colour
            entries.lastIndex
        }
    }
}
