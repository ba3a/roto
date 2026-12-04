package com.roto.core.image

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame

class NearestScaleTest {

    private val source = Raster.of(3, 2) { x, y -> Argb.of(x * 10, y * 10, 5, 100 + x) }

    @Test
    fun `each pixel becomes a k by k block`() {
        val scaled = NearestScale.scale(source, 3)

        assertEquals(Raster.of(9, 6) { x, y -> source[x / 3, y / 3] }, scaled)
    }

    @Test
    fun `the input is unchanged and never returned`() {
        val before = source.copy()

        val same = NearestScale.scale(source, 1)
        NearestScale.scale(source, 4)

        assertEquals(before, source)
        assertEquals(source, same)
        assertNotSame(source, same)
    }

    @Test
    fun `a factor outside 1 to 16 is refused`() {
        assertFailsWith<IllegalArgumentException> { NearestScale.scale(source, 0) }
        assertFailsWith<IllegalArgumentException> { NearestScale.scale(source, 17) }
    }

    @Test
    fun `a side of 4096 px is allowed`() {
        val scaled = NearestScale.scale(Raster(256, 1), 16)

        assertEquals(4096, scaled.width)
    }

    @Test
    fun `a side over 4096 px is refused with the size and the limit`() {
        val wide = assertFailsWith<IllegalArgumentException> { NearestScale.scale(Raster(257, 2), 16) }
        val tall = assertFailsWith<IllegalArgumentException> { NearestScale.scale(Raster(1, 2049), 2) }

        assertContains(wide.message.orEmpty(), "4112x32")
        assertContains(wide.message.orEmpty(), "4096")
        assertContains(tall.message.orEmpty(), "2x4098")
        assertContains(tall.message.orEmpty(), "4096")
    }
}
