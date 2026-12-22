package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import kotlin.math.abs

private const val COLOUR_COST = 1
private const val SILHOUETTE_COST = 4

/** A move by whole pixels. */
internal data class Offset(val dx: Int, val dy: Int)

/** The compared part of the first map; it may reach past the canvas. */
internal data class Window(val columns: IntRange, val rows: IntRange)

/** Two label maps of one size; [empty] is background, as is everything outside them. */
internal class LabelMaps(val from: IndexedRaster, val to: IndexedRaster, val empty: Int)

/** The best [offset], its [cost], and [full], the cost had every figure pixel there been a full mismatch. */
internal data class OffsetMatched(val offset: Offset, val cost: Int, val full: Int)

/** Where the pixels of a window of one draft are in another. */
internal object OffsetMatch {

    private val order = compareBy<Pair<OffsetMatched, Offset>>(
        { it.first.cost },
        { abs(it.first.offset.dx - it.second.dx) + abs(it.first.offset.dy - it.second.dy) },
        { it.first.offset.dy },
        { it.first.offset.dx },
    )

    /**
     * The offset within [radius] of [centre], on each axis, at which [window] of the first map differs
     * least from the second. Ties go to the offset nearest [centre] (`|dx| + |dy|`), then the lower
     * `dy`, then the lower `dx`.
     */
    fun best(maps: LabelMaps, window: Window, centre: Offset, radius: Int): OffsetMatched {
        val candidates = (centre.dy - radius..centre.dy + radius).flatMap { dy ->
            (centre.dx - radius..centre.dx + radius).map { dx -> compare(maps, window, Offset(dx, dy)) to centre }
        }
        return candidates.minWith(order).first
    }

    private fun compare(maps: LabelMaps, window: Window, offset: Offset): OffsetMatched {
        var cost = 0
        var full = 0
        for (y in window.rows) {
            for (x in window.columns) {
                val first = label(maps.from, x, y, maps.empty)
                val second = label(maps.to, x + offset.dx, y + offset.dy, maps.empty)
                if (first == maps.empty && second == maps.empty) continue
                full += SILHOUETTE_COST
                if (first == maps.empty || second == maps.empty) {
                    cost += SILHOUETTE_COST
                } else if (first != second) {
                    cost += COLOUR_COST
                }
            }
        }
        return OffsetMatched(offset, cost, full)
    }

}

/** The label at ([x], [y]) of [map]; [empty], background, outside it. */
internal fun label(map: IndexedRaster, x: Int, y: Int, empty: Int): Int =
    if (map.contains(x, y)) map[x, y] else empty
