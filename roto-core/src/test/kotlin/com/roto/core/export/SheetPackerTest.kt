package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.Raster
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SheetPackerTest {

    private fun solid(shade: Int, width: Int = 2, height: Int = 3) =
        Raster.of(width, height) { _, _ -> Argb.of(Argb.OPAQUE_ALPHA, shade, 0, 0) }

    private fun animation(stem: String, shades: List<Int>, tag: String = stem, width: Int = 2, height: Int = 3) =
        SheetAnimation(
            stem,
            tag,
            ExportFrames(stem, loop = true, frames = shades.map { ExportFrame(solid(it, width, height), it) }),
        )

    private val animations = listOf(animation("walk_down", listOf(1, 2, 3)), animation("idle_up", listOf(4, 5)))

    private fun positions(sheet: PackedSheet) = sheet.frames.map { it.x to it.y }

    @Test
    fun `frames fill rows of as many cells as maxWidth holds`() {
        val sheet = SheetPacker.pack(animations, maxWidth = 5)

        assertEquals(4, sheet.image.width)
        assertEquals(9, sheet.image.height)
        assertEquals(listOf(0 to 0, 2 to 0, 0 to 3, 2 to 3, 0 to 6), positions(sheet))
        val expected = Raster.of(4, 9) { x, y ->
            val index = y / 3 * 2 + x / 2
            if (index < 5) Argb.of(Argb.OPAQUE_ALPHA, index + 1, 0, 0) else 0
        }
        assertEquals(expected, sheet.image)
    }

    @Test
    fun `a wide maxWidth makes one row no wider than its frames`() {
        val sheet = SheetPacker.pack(animations, maxWidth = 2048)

        assertEquals(10, sheet.image.width)
        assertEquals(3, sheet.image.height)
        assertEquals(listOf(0 to 0, 2 to 0, 4 to 0, 6 to 0, 8 to 0), positions(sheet))
    }

    @Test
    fun `a maxWidth under one cell still makes one column`() {
        val sheet = SheetPacker.pack(animations, maxWidth = 1)

        assertEquals(2, sheet.image.width)
        assertEquals(15, sheet.image.height)
    }

    @Test
    fun `frames and tags follow the animations in order`() {
        val sheet = SheetPacker.pack(
            listOf(animation("walk_down", listOf(100, 120), tag = "hero_walk"), animation("idle_up", listOf(40))),
            maxWidth = 2048,
        )

        assertEquals(
            listOf("walk_down_000.png", "walk_down_001.png", "idle_up_000.png"),
            sheet.frames.map { it.filename },
        )
        assertEquals(listOf(100, 120, 40), sheet.frames.map { it.durationMs })
        assertEquals(listOf(SheetTag("hero_walk", 0, 1), SheetTag("idle_up", 2, 2)), sheet.tags)
        assertEquals(listOf(2 to 3), sheet.frames.map { it.width to it.height }.distinct())
    }

    @Test
    fun `a sheet of exactly the limit is packed`() {
        val sheet = SheetPacker.pack(listOf(animation("a", listOf(1, 2), width = 8192, height = 1)), maxWidth = 20_000)

        assertEquals(16_384, sheet.image.width)
    }

    @Test
    fun `an oversize sheet is refused with its size`() {
        val tall = assertFailsWith<IllegalArgumentException> {
            SheetPacker.pack(listOf(animation("a", listOf(1, 2, 3), width = 1, height = 8192)), maxWidth = 1)
        }
        assertContains(tall.message.orEmpty(), "1x24576")
        assertContains(tall.message.orEmpty(), "16384")
        val wide = assertFailsWith<IllegalArgumentException> {
            SheetPacker.pack(listOf(animation("a", listOf(1, 2, 3), width = 8192, height = 1)), maxWidth = 100_000)
        }
        assertContains(wide.message.orEmpty(), "24576x1")
    }

    @Test
    fun `no animations, cells of different sizes, repeated stems and a maxWidth under 1 are refused`() {
        assertFailsWith<IllegalArgumentException> { SheetPacker.pack(emptyList(), maxWidth = 64) }
        assertFailsWith<IllegalArgumentException> {
            SheetPacker.pack(listOf(animation("a", listOf(1)), animation("b", listOf(1), width = 3)), maxWidth = 64)
        }
        assertFailsWith<IllegalArgumentException> {
            SheetPacker.pack(listOf(animation("a", listOf(1)), animation("a", listOf(2))), maxWidth = 64)
        }
        assertFailsWith<IllegalArgumentException> { SheetPacker.pack(animations, maxWidth = 0) }
    }
}
