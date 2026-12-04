package com.roto.core.export

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WebpTimingTest {

    private val header = WebpChunk("VP8X", ByteArray(10))
    private val animation = WebpChunk("ANIM", ByteArray(6))

    private fun file(vararg durations: Int) =
        WebpLayout.file(header, animation, *durations.map { WebpLayout.frame(it) }.toTypedArray())

    @Test
    fun `only the last frame's duration changes`() {
        val source = file(33, 500, 40)
        val original = source.copyOf()

        val fixed = WebpTiming.withTotal(source, 633)

        assertContentEquals(file(33, 500, 100), fixed)
        assertContentEquals(original, source)
    }

    @Test
    fun `chunks of odd length are padded over`() {
        val source = WebpLayout.file(WebpLayout.frame(10, payload = 4), WebpLayout.frame(10, payload = 5))

        assertEquals(listOf(10, 70_000), WebpLayout.durations(WebpTiming.withTotal(source, 70_010)))
    }

    @Test
    fun `the whole 24 bit range is written`() {
        assertEquals(listOf(5, 1), WebpLayout.durations(WebpTiming.withTotal(file(5, 40), 6)))
        assertEquals(
            listOf(5, 16_777_215),
            WebpLayout.durations(WebpTiming.withTotal(file(5, 40), 16_777_220)),
        )
    }

    @Test
    fun `a last duration outside 24 bits is refused`() {
        listOf(5L, 16_777_221L).forEach { total ->
            val refused = assertFailsWith<IllegalArgumentException> { WebpTiming.withTotal(file(5, 40), total) }

            assertContains(refused.message.orEmpty(), "16777215")
        }
    }

    @Test
    fun `a still picture is left alone`() {
        val still = WebpLayout.file(WebpChunk("VP8L", byteArrayOf(1, 2, 3)))

        assertContentEquals(still, WebpTiming.withTotal(still, 500))
    }

    @Test
    fun `bytes that are not a whole WebP are refused`() {
        val truncated = file(33, 40).let { it.copyOf(it.size - 8) }
        val shortFrame = WebpLayout.file(WebpChunk("ANMF", ByteArray(8)))

        listOf(ByteArray(0), "GIF89a, not RIFF".toByteArray(), truncated, shortFrame).forEach { bytes ->
            assertFailsWith<IllegalArgumentException> { WebpTiming.withTotal(bytes, 500) }
        }
    }
}
