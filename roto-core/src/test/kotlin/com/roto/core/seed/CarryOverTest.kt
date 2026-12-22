package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import com.roto.core.seed.SeedFixtures.raster
import kotlin.test.Test
import kotlin.test.assertEquals

class CarryOverTest {

    private fun carry(
        art: IndexedRaster,
        from: IndexedRaster,
        to: IndexedRaster,
        covered: List<IndexedRaster> = emptyList(),
    ) = CarryOver.carry(art, LabelMaps(from, to, empty = 0), covered)

    /** [map] with every figure pixel painted [colour], or only those [keep] holds for. */
    private fun painted(map: IndexedRaster, colour: Int, keep: (x: Int, y: Int) -> Boolean = { _, _ -> true }) =
        IndexedRaster.of(map.width, map.height) { x, y -> if (map[x, y] != 0 && keep(x, y)) colour else 0 }

    private val still = raster(
        "............",
        ".1111.......",
        ".1111..22222",
        ".1111.......",
        ".1111.......",
        "............",
        "............",
        "............",
    )

    @Test
    fun `a still torso is copied and a moving arm is not`() {
        val moved = raster(
            "............",
            ".1111.......",
            ".1111.......",
            ".1111.......",
            ".1111.......",
            "............",
            ".......22222",
            "............",
        )

        assertEquals(painted(still, 3) { x, _ -> x < 5 }, carry(painted(still, 3), still, moved))
    }

    @Test
    fun `a bob is absorbed`() {
        val bobbed = raster(
            "............",
            "............",
            ".1111.......",
            ".1111.......",
            ".1111.......",
            ".1111.......",
            ".......22222",
            "............",
        )
        val expected = IndexedRaster.of(12, 8) { x, y -> if (x in 1..4 && y in 2..5) 3 else 0 }

        assertEquals(expected, carry(painted(still, 3), still, bobbed))
    }

    private val wide = IndexedRaster.of(12, 8) { _, _ -> 1 }

    @Test
    fun `a region of 7 pixels is dropped and one of 8 kept, joined by corners too`() {
        val art = raster(
            "3333333.....",
            "............",
            "............",
            "4444........",
            "....4444....",
            "............",
            "............",
            "............",
        )
        val expected = raster(
            "............",
            "............",
            "............",
            "4444........",
            "....4444....",
            "............",
            "............",
            "............",
        )

        assertEquals(expected, carry(art, wide, wide))
    }

    @Test
    fun `pixels a part covers in the source are dropped`() {
        val art = painted(wide, 3)
        val head = IndexedRaster.of(12, 8) { x, y -> if (x < 3 && y < 3) 5 else 0 }

        val expected = IndexedRaster.of(12, 8) { x, y -> if (x < 3 && y < 3) 0 else 3 }

        assertEquals(expected, carry(art, wide, wide, listOf(head)))
    }

    @Test
    fun `a draft of background only gives nothing`() {
        val none = IndexedRaster.of(12, 8) { _, _ -> 0 }

        assertEquals(none, carry(painted(wide, 3), none, none))
    }
}
