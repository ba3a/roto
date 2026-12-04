package com.roto.core.export

import java.io.ByteArrayOutputStream

/** One chunk of a WebP file, as the tests build and read them, independently of the code under test. */
internal class WebpChunk(val type: String, val data: ByteArray) {
    fun littleEndian(at: Int, bytes: Int): Int =
        (bytes - 1 downTo 0).fold(0) { value, i -> (value shl 8) or (data[at + i].toInt() and 0xFF) }
}

internal object WebpLayout {

    private const val DURATION_AT = 12
    private const val LOOP_AT = 4

    /** A RIFF WebP file of [chunks], each padded to an even length. */
    fun file(vararg chunks: WebpChunk): ByteArray {
        val body = ByteArrayOutputStream()
        body.write("WEBP".toByteArray())
        chunks.forEach { chunk ->
            body.write(chunk.type.toByteArray())
            body.write(littleEndianBytes(chunk.data.size, 4))
            body.write(chunk.data)
            if (chunk.data.size % 2 != 0) body.write(0)
        }
        return "RIFF".toByteArray() + littleEndianBytes(body.size(), 4) + body.toByteArray()
    }

    /** An `ANMF` chunk lasting [durationMs], with [payload] bytes of frame data after its header. */
    fun frame(durationMs: Int, payload: Int = 5): WebpChunk {
        val header = ByteArray(DURATION_AT) { 7 }
        return WebpChunk("ANMF", header + littleEndianBytes(durationMs, 3) + ByteArray(1 + payload) { 9 })
    }

    fun chunks(bytes: ByteArray): List<WebpChunk> {
        val found = mutableListOf<WebpChunk>()
        var at = 12
        while (at < bytes.size) {
            val size = WebpChunk("", bytes.copyOfRange(at + 4, at + 8)).littleEndian(0, 4)
            found += WebpChunk(String(bytes, at, 4, Charsets.US_ASCII), bytes.copyOfRange(at + 8, at + 8 + size))
            at += 8 + size + size % 2
        }
        return found
    }

    fun durations(bytes: ByteArray): List<Int> =
        chunks(bytes).filter { it.type == "ANMF" }.map { it.littleEndian(DURATION_AT, 3) }

    fun loopCount(bytes: ByteArray): Int = chunks(bytes).single { it.type == "ANIM" }.littleEndian(LOOP_AT, 2)

    private fun littleEndianBytes(value: Int, bytes: Int) = ByteArray(bytes) { (value ushr (8 * it)).toByte() }
}
