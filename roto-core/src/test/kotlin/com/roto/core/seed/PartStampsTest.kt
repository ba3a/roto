package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartStampsTest {

    private val size = 16

    /** A figure whose head (two colours, 3x3) has its top-left corner at ([x], [y]), over a torso. */
    private fun figure(x: Int, y: Int): IndexedRaster = IndexedRaster.of(size, size) { column, row ->
        val dx = column - x
        val dy = row - y
        when {
            dx in 0..2 && dy in 0..2 -> if (dy == 0) 2 else 1
            dx == 1 && dy in 3..6 -> 3
            else -> 0
        }
    }

    /** The part: four pixels of colour 4 over the head at ([x], [y]). */
    private fun part(x: Int, y: Int): IndexedRaster = IndexedRaster.of(size, size) { column, row ->
        if (column - x in 0..1 && row - y in 0..1) 4 else 0
    }

    private fun poses(count: Int, vararg painted: Pair<Int, IndexedRaster>): List<IndexedRaster?> =
        List(count) { frame -> painted.toMap()[frame] }

    private fun place(poses: List<IndexedRaster?>, drafts: List<IndexedRaster>, loop: Boolean = true) =
        PartStamps.place(poses, drafts, 0, loop)

    @Test
    fun `a part drawn on one frame follows a 1 px bob over 8 frames`() {
        val bob = listOf(0, 1, 0, -1, 0, 1, 0, -1)
        val drafts = bob.map { figure(6, 4 + it) }

        val stamps = place(poses(8, 0 to part(6, 4)), drafts)

        assertEquals(bob.map { part(6, 4 + it) }, stamps.map { it?.image })
    }

    @Test
    fun `errors do not add up as the search moves outward`() {
        val drafts = (0..5).map { figure(2 + 2 * it, 4) }

        val stamps = place(poses(6, 0 to part(2, 4)), drafts, loop = false)

        assertEquals((0..5).map { part(2 + 2 * it, 4) }, stamps.map { it?.image })
    }

    @Test
    fun `the nearest pose is counted around the loop only when the clip loops, a tie taking the earlier frame`() {
        assertEquals(listOf(1, 1, 1, 1, 5, 5, 5, 1), (0..7).map { PartStamps.nearest(it, listOf(1, 5), 8, true) })
        assertEquals(listOf(1, 1, 1, 1, 5, 5, 5, 5), (0..7).map { PartStamps.nearest(it, listOf(1, 5), 8, false) })

        val drafts = List(8) { figure(6, 4) }
        val poses = poses(8, 1 to part(6, 4), 5 to part(7, 5))
        assertEquals(1, place(poses, drafts)[7]?.pose)
        assertEquals(5, place(poses, drafts, loop = false)[7]?.pose)
    }

    @Test
    fun `a failed match leaves the frame empty and the next search keeps the last good centre`() {
        // Radius 2: frame 2 is 4 px from the pose, reachable only from the centre of frame 1.
        val drafts = listOf(figure(2, 4), figure(4, 4), IndexedRaster(size, size), figure(6, 4))

        val stamps = place(poses(4, 0 to part(2, 4)), drafts, loop = false)

        assertNull(stamps[2]?.image)
        assertEquals(100, stamps[2]?.cost)
        assertEquals(part(6, 4), stamps[3]?.image)
    }

    @Test
    fun `a stamp is clipped at the canvas edge`() {
        val drafts = listOf(figure(13, 4), figure(14, 4))

        val stamps = place(poses(2, 0 to part(14, 4)), drafts, loop = false)

        val clipped = IndexedRaster.of(size, size) { x, y -> if (x == 15 && y in 4..5) 4 else 0 }
        assertEquals(clipped, stamps[1]?.image)
    }

    @Test
    fun `without a pose there is no stamp`() {
        assertEquals(listOf(null, null), place(poses(2), listOf(figure(6, 4), figure(6, 4))))
    }
}
