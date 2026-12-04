package com.roto.core.export

import java.io.ByteArrayOutputStream

private const val MAX_CODE_BITS = 12
private const val TABLE_LIMIT = 1 shl MAX_CODE_BITS
private const val BYTE_BITS = 8
private const val BYTE_MASK = 0xFF

/**
 * GIF's variable-width LZW: codes start one bit wider than the minimum code size, grow to 12 bits and
 * are packed low bit first. A full table of 4096 codes is cleared and built anew.
 */
internal object GifLzw {

    /**
     * The code stream, not yet cut into sub-blocks, for [indices]: at least one colour index, each
     * below `1 shl minCodeSize`.
     */
    fun compress(indices: ByteArray, minCodeSize: Int): ByteArray {
        val clear = 1 shl minCodeSize
        val end = clear + 1
        val codes = CodeStream(minCodeSize + 1)
        // Looked up only, never iterated, so its order cannot reach the output.
        val table = HashMap<Int, Int>()
        var next = end + 1
        codes.write(clear)
        var prefix = indices[0].toInt() and BYTE_MASK
        for (i in 1 until indices.size) {
            val index = indices[i].toInt() and BYTE_MASK
            val key = (prefix shl BYTE_BITS) or index
            val known = table[key]
            if (known != null) {
                prefix = known
                continue
            }
            codes.write(prefix)
            if (next < TABLE_LIMIT) {
                table[key] = next++
                codes.widenFor(next)
            } else {
                codes.write(clear)
                codes.width = minCodeSize + 1
                table.clear()
                next = end + 1
            }
            prefix = index
        }
        codes.write(prefix)
        // A reader adds a table entry for the last code too, and may widen before it reads the end code.
        codes.widenFor(next + 1)
        codes.write(end)
        return codes.toByteArray()
    }

    private class CodeStream(var width: Int) {
        private val bytes = ByteArrayOutputStream()
        private var pending = 0
        private var pendingBits = 0

        fun write(code: Int) {
            pending = pending or (code shl pendingBits)
            pendingBits += width
            while (pendingBits >= BYTE_BITS) {
                bytes.write(pending and BYTE_MASK)
                pending = pending ushr BYTE_BITS
                pendingBits -= BYTE_BITS
            }
        }

        /** Widens the codes once a table whose next free code is [next] has outgrown them. */
        fun widenFor(next: Int) {
            if (next > (1 shl width) && width < MAX_CODE_BITS) width++
        }

        fun toByteArray(): ByteArray {
            if (pendingBits > 0) bytes.write(pending and BYTE_MASK)
            pendingBits = 0
            return bytes.toByteArray()
        }
    }
}
