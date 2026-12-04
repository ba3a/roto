package com.roto.core.export

import java.io.ByteArrayOutputStream

/**
 * A deliberately naive GIF89a parser and LZW decoder, written straight from the format spec and
 * independent of the production code, so encoder tests do not trust the encoder's own idea of the format.
 * It accepts only what a full-canvas animation with one global colour table needs, and fails on the rest.
 */
internal class GifLayout(bytes: ByteArray) {
    val width: Int
    val height: Int

    /** The global colour table as `0xRRGGBB`. */
    val colours: List<Int>

    /** The loop count of the NETSCAPE2.0 extension, or `null` without one. */
    val loopCount: Int?
    val frames: List<Frame>

    class Frame(
        val delay: Int,
        val disposal: Int,
        val transparentIndex: Int?,
        val indices: IntArray,
        val clearCodes: Int,
    )

    private class Control(val delay: Int, val disposal: Int, val transparentIndex: Int?)

    private val data = bytes
    private var position = 0

    init {
        check(String(take(6), Charsets.US_ASCII) == "GIF89a") { "Not a GIF89a file" }
        width = u16()
        height = u16()
        val packed = u8()
        check(packed and 0x80 != 0) { "No global colour table" }
        u8()
        u8()
        colours = List(2 shl (packed and 0x07)) { (u8() shl 16) or (u8() shl 8) or u8() }
        var loop: Int? = null
        var control: Control? = null
        val read = mutableListOf<Frame>()
        var introducer = u8()
        while (introducer != 0x3B) {
            when (introducer) {
                0x21 -> when (val label = u8()) {
                    0xF9 -> control = readControl()
                    0xFF -> {
                        check(loop == null && read.isEmpty()) { "The loop extension comes once, before the frames" }
                        loop = readLoop()
                    }
                    else -> error("Unexpected extension $label")
                }
                0x2C -> {
                    val current = checkNotNull(control) { "A frame without a graphic control extension" }
                    read += readImage(current)
                    control = null
                }
                else -> error("Unexpected block $introducer at ${position - 1}")
            }
            introducer = u8()
        }
        check(position == data.size) { "${data.size - position} bytes after the trailer" }
        loopCount = loop
        frames = read
    }

    private fun readControl(): Control {
        check(u8() == 4) { "Bad graphic control size" }
        val packed = u8()
        val delay = u16()
        val index = u8()
        check(u8() == 0) { "Unterminated graphic control extension" }
        return Control(delay, (packed shr 2) and 0x07, if (packed and 1 != 0) index else null)
    }

    private fun readLoop(): Int {
        check(u8() == 11) { "Bad application extension size" }
        check(String(take(11), Charsets.US_ASCII) == "NETSCAPE2.0") { "Unknown application extension" }
        val body = subBlocks()
        check(body.size == 3 && body[0].toInt() == 1) { "Bad loop sub-block" }
        return (body[1].toInt() and 0xFF) or ((body[2].toInt() and 0xFF) shl 8)
    }

    private fun readImage(control: Control): Frame {
        check(u16() == 0 && u16() == 0) { "A frame is not at the origin" }
        check(u16() == width && u16() == height) { "A frame is not full canvas" }
        check(u8() == 0) { "Local colour table or interlace" }
        val minCodeSize = u8()
        check(minCodeSize in 2..8) { "Bad minimum code size $minCodeSize" }
        val decoded = LzwReader(subBlocks(), minCodeSize).read()
        check(decoded.indices.size == width * height) { "${decoded.indices.size} pixels in a ${width}x$height frame" }
        check(decoded.indices.all { it < colours.size }) { "An index is beyond the colour table" }
        return Frame(control.delay, control.disposal, control.transparentIndex, decoded.indices, decoded.clearCodes)
    }

    private fun subBlocks(): ByteArray {
        val out = ByteArrayOutputStream()
        var length = u8()
        while (length != 0) {
            out.write(take(length))
            length = u8()
        }
        return out.toByteArray()
    }

    private fun take(count: Int): ByteArray = data.copyOfRange(position, position + count).also { position += count }

    private fun u8(): Int = data[position++].toInt() and 0xFF

    private fun u16(): Int = u8() or (u8() shl 8)
}

private class Decoded(val indices: IntArray, val clearCodes: Int)

/** The decoder's side of GIF's LZW: it learns each table entry one code after the encoder does. */
private class LzwReader(private val stream: ByteArray, private val minCodeSize: Int) {
    private val clear = 1 shl minCodeSize
    private val end = clear + 1
    private val table = arrayOfNulls<IntArray>(4096).also { for (i in 0 until clear) it[i] = intArrayOf(i) }
    private var size = minCodeSize + 1
    private var next = end + 1
    private var previous: IntArray? = null
    private var bit = 0

    fun read(): Decoded {
        var clears = 0
        val out = mutableListOf<Int>()
        var current = code()
        check(current == clear) { "The stream does not start with a clear code" }
        while (current != end) {
            if (current == clear) {
                clears++
                size = minCodeSize + 1
                next = end + 1
                previous = null
            } else {
                expand(current).forEach { out += it }
            }
            current = code()
        }
        check((bit + 7) / 8 == stream.size) { "Bytes after the end code" }
        return Decoded(out.toIntArray(), clears)
    }

    private fun code(): Int {
        var value = 0
        for (i in 0 until size) {
            check(bit / 8 < stream.size) { "The code stream ends without an end code" }
            value = value or (((stream[bit / 8].toInt() shr (bit % 8)) and 1) shl i)
            bit++
        }
        return value
    }

    private fun expand(code: Int): IntArray {
        val before = previous
        check(before == null || next < 4096) { "The table is full and was not cleared" }
        val entry = (if (code < next) table[code] else null) ?: run {
            check(code == next && before != null) { "Code $code is not in the table" }
            before + before[0]
        }
        if (before != null) {
            table[next] = before + entry[0]
            next++
            if (next == 1 shl size && size < 12) size++
        }
        previous = entry
        return entry
    }
}
