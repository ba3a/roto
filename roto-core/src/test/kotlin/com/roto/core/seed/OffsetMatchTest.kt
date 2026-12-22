package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import com.roto.core.seed.SeedFixtures.raster
import kotlin.test.Test
import kotlin.test.assertEquals

class OffsetMatchTest {

    private fun match(from: IndexedRaster, to: IndexedRaster, centre: Offset = Offset(0, 0), radius: Int = 2) =
        OffsetMatch.best(LabelMaps(from, to, 0), Window(-3..7, -3..7), centre, radius)

    private val dot = raster(".....", ".....", "..1..", ".....", ".....")

    private fun dotAt(x: Int, y: Int, label: Int = 1) =
        IndexedRaster.of(5, 5) { column, row -> if (column == x && row == y) label else 0 }

    @Test
    fun `a moved figure is found at its offset`() {
        assertEquals(OffsetMatched(Offset(2, -1), cost = 0, full = 4), match(dot, dotAt(4, 1)))
    }

    @Test
    fun `pixels cost 0 when equal, 1 for two figure colours and 4 against background`() {
        val cost = { to: IndexedRaster -> match(dot, to, radius = 0).cost }

        assertEquals(0, cost(dot))
        assertEquals(1, cost(dotAt(2, 2, label = 2)))
        assertEquals(4, cost(IndexedRaster(5, 5)))
    }

    @Test
    fun `the full mismatch counts every window pixel that is figure in either map`() {
        assertEquals(OffsetMatched(Offset(0, 0), cost = 8, full = 8), match(dot, dotAt(0, 0), radius = 0))
    }

    @Test
    fun `outside the canvas is background`() {
        val corner = dotAt(4, 4)
        val matched = OffsetMatch.best(LabelMaps(corner, corner, 0), Window(3..6, 3..6), Offset(1, 0), 0)

        assertEquals(8, matched.cost)
    }

    @Test
    fun `the search stops at its radius around the centre`() {
        val far = dotAt(4, 2)

        assertEquals(Offset(0, 0), match(dot, far, radius = 1).offset)
        assertEquals(Offset(2, 0), match(dot, far, centre = Offset(1, 0), radius = 1).offset)
    }

    @Test
    fun `ties go to the nearest offset from the centre, then the lower dy, then the lower dx`() {
        // Nothing matches anywhere: every offset that misses both dots costs the same.
        val none = IndexedRaster(5, 5)
        assertEquals(Offset(1, 1), match(none, none, centre = Offset(1, 1)).offset)

        val twice = { a: Pair<Int, Int>, b: Pair<Int, Int> ->
            IndexedRaster.of(5, 5) { x, y -> if (x to y == a || x to y == b) 1 else 0 }
        }
        // Two equally good places: distance 1 beats distance 2.
        assertEquals(Offset(1, 0), match(dot, twice(3 to 2, 0 to 2)).offset)
        // Equal distance: the lower dy.
        assertEquals(Offset(0, -1), match(dot, twice(2 to 1, 1 to 2)).offset)
        // Equal distance and dy: the lower dx.
        assertEquals(Offset(-1, 0), match(dot, twice(1 to 2, 3 to 2)).offset)
    }
}
