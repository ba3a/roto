package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import com.roto.core.mask.Connectivity
import com.roto.core.mask.Flood

private const val RADIUS = 2

/**
 * The painted pixels of a frame taken to a frame where the draft did not change. One offset moves the
 * whole figure, which absorbs the bob; a pixel is unchanged when it and its eight neighbours have equal
 * draft labels at that offset and at least one of them is figure.
 */
internal object CarryOver {

    /**
     * What [art], painted over the draft `maps.from`, gives the frame with the draft `maps.to`: its
     * unchanged pixels, without specks and without those a part in [covered], at its place on the source
     * frame, holds.
     */
    fun carry(art: IndexedRaster, maps: LabelMaps, covered: List<IndexedRaster>): IndexedRaster {
        val empty = maps.empty
        val width = art.width
        val height = art.height
        // Wide enough that a figure pixel of either draft at the canvas edge is compared at every offset.
        val window = Window(-RADIUS until width + RADIUS, -RADIUS until height + RADIUS)
        val offset = OffsetMatch.best(maps, window, Offset(0, 0), RADIUS).offset
        val copied = BooleanArray(width * height) {
            val x = it % width
            val y = it / width
            art[x, y] != empty && unchanged(maps, x, y, offset)
        }
        val kept = withoutSpecks(copied, width, height)
        covered.forEach { part ->
            for (i in kept.indices) if (part[i % width, i / width] != empty) kept[i] = false
        }
        return IndexedRaster.of(width, height) { x, y ->
            val fromX = x - offset.dx
            val fromY = y - offset.dy
            if (art.contains(fromX, fromY) && kept[fromY * width + fromX]) art[fromX, fromY] else empty
        }
    }

    private fun unchanged(maps: LabelMaps, x: Int, y: Int, offset: Offset): Boolean {
        var figure = false
        for (row in y - 1..y + 1) {
            for (column in x - 1..x + 1) {
                val label = label(maps.from, column, row, maps.empty)
                if (label != label(maps.to, column + offset.dx, row + offset.dy, maps.empty)) return false
                if (label != maps.empty) figure = true
            }
        }
        return figure
    }

    /** [pixels] without the connected regions under the rule. */
    private fun withoutSpecks(pixels: BooleanArray, width: Int, height: Int): BooleanArray {
        val labels = IntArray(pixels.size)
        val flood = Flood(width, height, Connectivity.EIGHT)
        val sizes = mutableListOf<Int>()
        for (seed in pixels.indices) {
            if (pixels[seed] && labels[seed] == 0) {
                sizes += flood.fill(intArrayOf(seed), labels, sizes.size + 1) { pixels[it] }
            }
        }
        return BooleanArray(pixels.size) { pixels[it] && sizes[labels[it] - 1] >= SeedRules.MIN_CARRIED_REGION }
    }
}
