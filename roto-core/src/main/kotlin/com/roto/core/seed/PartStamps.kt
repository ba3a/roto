package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import kotlin.math.abs

private const val PERCENT = 100

/**
 * What a part gives one frame.
 *
 * @property pose the frame whose drawing of the part is used; 0 for a borrowed part
 * @property image the drawing moved to the frame, at canvas size, or null when its place was not found
 * @property cost the match's share of a full mismatch, in percent, rounded up
 */
internal class Stamp(val pose: Int, val image: IndexedRaster?, val cost: Int)

/**
 * A part drawn on some frames, placed on every frame where the draft under it moved to. Each drawing is
 * a pose; a frame uses the nearest one. The search moves outward from the pose's frame, centred on the
 * offset of the neighbour nearer to it, and always compares with the pose's frame, so errors do not add up.
 */
internal object PartStamps {

    /**
     * The stamp of every frame, or nulls when [poses], the part's drawing per frame at canvas size, has
     * none. [drafts] are the frames' drafts with [empty] as background.
     */
    fun place(poses: List<IndexedRaster?>, drafts: List<IndexedRaster>, empty: Int, loop: Boolean): List<Stamp?> {
        val drawn = poses.indices.filter { poses[it] != null }
        if (drawn.isEmpty()) return List(drafts.size) { null }
        val paths = drafts.indices.map { path(it, nearest(it, drawn, drafts.size, loop), drafts.size, loop) }
        val centres = arrayOfNulls<Offset>(drafts.size)
        val stamps = arrayOfNulls<Stamp>(drafts.size)
        // Nearest first, so the neighbour a search is centred on is always done.
        drafts.indices.sortedBy { paths[it].distance }.forEach { frame ->
            val path = paths[frame]
            val pose = requireNotNull(poses[path.pose])
            val centre = if (path.distance == 0) Offset(0, 0) else requireNotNull(centres[path.neighbour])
            val radius = if (path.distance == 0) 0 else drafts[frame].height / SeedRules.SEARCH_RADIUS_DIVISOR
            val maps = LabelMaps(drafts[path.pose], drafts[frame], empty)
            val found = OffsetMatch.best(maps, window(pose, empty), centre, radius)
            // The pose's own frame holds the part as drawn, whatever its window compares.
            val good = path.distance == 0 || good(found)
            centres[frame] = if (good) found.offset else centre
            stamps[frame] = stamp(path.pose, pose, found, good, empty)
        }
        return stamps.toList()
    }

    /**
     * The stamp of every frame for [pose], a part borrowed with the draft [poseDraft] under it. The
     * frames are searched in order: from no offset with the wide radius until one is found, then around
     * the last offset found.
     */
    fun placeBorrowed(
        pose: IndexedRaster,
        poseDraft: IndexedRaster,
        drafts: List<IndexedRaster>,
        empty: Int,
    ): List<Stamp?> {
        var last: Offset? = null
        val window = window(pose, empty)
        return drafts.map { draft ->
            val divisor = if (last == null) SeedRules.BORROWED_RADIUS_DIVISOR else SeedRules.SEARCH_RADIUS_DIVISOR
            val maps = LabelMaps(poseDraft, draft, empty)
            val found = OffsetMatch.best(maps, window, last ?: Offset(0, 0), draft.height / divisor)
            val good = good(found)
            if (good) last = found.offset
            stamp(0, pose, found, good, empty)
        }
    }

    private fun good(found: OffsetMatched): Boolean =
        found.cost * PERCENT <= found.full * SeedRules.MAX_MISMATCH_PERCENT

    private fun stamp(frame: Int, pose: IndexedRaster, found: OffsetMatched, good: Boolean, empty: Int): Stamp {
        val share = if (found.full == 0) 0 else (found.cost * PERCENT + found.full - 1) / found.full
        return Stamp(frame, if (good) moved(pose, found.offset, empty) else null, share)
    }

    /**
     * The frame of [sources] nearest to [frame] among [count], counted around the loop when [loop] is
     * set; a tie takes the earlier frame.
     */
    fun nearest(frame: Int, sources: List<Int>, count: Int, loop: Boolean): Int =
        sources.minWith(compareBy<Int>({ distance(frame, it, count, loop) }, { it }))

    private fun distance(a: Int, b: Int, count: Int, loop: Boolean): Int {
        val apart = abs(a - b)
        return if (loop) minOf(apart, count - apart) else apart
    }

    /** A frame's way to its pose: how far, and the next frame on it. */
    private class Path(val pose: Int, val distance: Int, val neighbour: Int)

    private fun path(frame: Int, pose: Int, count: Int, loop: Boolean): Path {
        val forward = if (loop) Math.floorMod(frame - pose, count) else frame - pose
        val after = if (loop) forward <= count - forward else forward >= 0
        val neighbour = Math.floorMod(if (after) frame - 1 else frame + 1, count)
        return Path(pose, distance(frame, pose, count, loop), neighbour)
    }

    /** The bounding box of the part's pixels, grown by the margin. */
    private fun window(pose: IndexedRaster, empty: Int): Window {
        val columns = (0 until pose.width).filter { x -> (0 until pose.height).any { pose[x, it] != empty } }
        val rows = (0 until pose.height).filter { y -> (0 until pose.width).any { pose[it, y] != empty } }
        val margin = SeedRules.PART_WINDOW_MARGIN
        return Window(
            columns.first() - margin..columns.last() + margin,
            rows.first() - margin..rows.last() + margin,
        )
    }

    private fun moved(pose: IndexedRaster, offset: Offset, empty: Int): IndexedRaster =
        IndexedRaster.of(pose.width, pose.height) { x, y ->
            val fromX = x - offset.dx
            val fromY = y - offset.dy
            if (pose.contains(fromX, fromY)) pose[fromX, fromY] else empty
        }
}
