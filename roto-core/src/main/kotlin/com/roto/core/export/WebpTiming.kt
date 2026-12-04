package com.roto.core.export

private const val FILE_HEADER_SIZE = 12
private const val TAG_LENGTH = 4
private const val CHUNK_HEADER_SIZE = 8
private const val FORM_AT = 8
private const val FRAME = "ANMF"
private const val DURATION_AT = 12
private const val DURATION_BYTES = 3
private const val MAX_DURATION_MS = 0xFFFFFF

/**
 * Corrects the timing of an animated WebP as `ffmpeg` writes it: every frame duration is right except the
 * last one's. Works on the RIFF bytes alone, so no picture data is decoded or rewritten.
 */
object WebpTiming {

    /**
     * A copy of [webp] whose last `ANMF` frame lasts [totalMs] less the durations of the frames before it.
     * A still WebP, with no `ANMF` chunk, comes back unchanged. Bytes that are not a whole WebP file, or a
     * last duration outside 1 to 16777215 ms, are refused with an [IllegalArgumentException].
     */
    fun withTotal(webp: ByteArray, totalMs: Long): ByteArray {
        val durations = durationOffsets(webp)
        if (durations.isEmpty()) return webp
        val last = totalMs - durations.dropLast(1).sumOf { read(webp, it, DURATION_BYTES) }
        require(last in 1..MAX_DURATION_MS) {
            "The last WebP frame must last 1 to $MAX_DURATION_MS ms, it would last $last"
        }
        val fixed = webp.copyOf()
        repeat(DURATION_BYTES) { fixed[durations.last() + it] = (last shr (Byte.SIZE_BITS * it)).toByte() }
        return fixed
    }

    /** Where each `ANMF` chunk of [webp] holds its duration, in file order. */
    private fun durationOffsets(webp: ByteArray): List<Int> {
        require(webp.size >= FILE_HEADER_SIZE && tag(webp, 0) == "RIFF" && tag(webp, FORM_AT) == "WEBP") {
            "Not a WebP file"
        }
        val offsets = mutableListOf<Int>()
        var at = FILE_HEADER_SIZE
        while (at < webp.size) {
            val data = at + CHUNK_HEADER_SIZE
            require(data <= webp.size) { "The WebP file ends inside a chunk header" }
            val size = read(webp, at + TAG_LENGTH, TAG_LENGTH)
            require(size <= webp.size - data) { "The WebP file ends inside its ${tag(webp, at)} chunk" }
            if (tag(webp, at) == FRAME) {
                require(size >= DURATION_AT + DURATION_BYTES) { "A WebP frame chunk is too short for its duration" }
                offsets += data + DURATION_AT
            }
            // A chunk of odd length is followed by one padding byte.
            at = data + size.toInt() + (size % 2).toInt()
        }
        return offsets
    }

    private fun tag(bytes: ByteArray, at: Int): String = String(bytes, at, TAG_LENGTH, Charsets.US_ASCII)

    /** The unsigned little-endian number in the [length] bytes at [at]. */
    private fun read(bytes: ByteArray, at: Int, length: Int): Long =
        (length - 1 downTo 0).fold(0L) { value, i -> (value shl Byte.SIZE_BITS) or bytes[at + i].toUByte().toLong() }
}
