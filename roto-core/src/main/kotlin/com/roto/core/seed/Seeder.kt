package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import com.roto.core.palette.RampSet

/**
 * The seed images of a clip, one per frame with null where there is none, and what was done.
 *
 * @property images the proposed art per frame, in the file's palette indices
 * @property report what was seeded and what was not
 */
class SeedResult(val images: List<IndexedRaster?>, val report: SeedReport)

/** Proposes art for the frames that have none. A frame with any painted pixel is never seeded. */
object Seeder {

    /**
     * Seeds [clip] from [source] as [settings] say; [ramps] is read only for a swap. A swap the
     * ramps or the file's palette do not allow is an [IllegalArgumentException].
     */
    fun seed(
        clip: String,
        source: SeedSource,
        settings: SeedSettings,
        ramps: () -> RampSet,
        loop: Boolean,
    ): SeedResult {
        val count = source.frames.size
        val none = List<IndexedRaster?>(count) { null }
        val unpainted = source.frames.indices.filter { source.frames[it].art == null }
        if (unpainted.isEmpty()) return SeedResult(none, SeedReport(clip, count, nothingToSeed = true))
        val halfCycle = settings.halfCycle
        val limbs = settings.pairs.takeIf { halfCycle == HalfCycle.SWAP && it.isNotEmpty() }
            ?.let { LimbSwap(ramps(), it) }
        val drafts = source.frames.map { it.draft }
        val skipped = if (halfCycle == null) {
            "it is off for this clip"
        } else {
            HalfCycleSeed.skipReason(drafts, source.transparentIndex, loop, halfCycle, settings.pairs)
        }
        val sources = if (skipped != null) {
            emptyMap()
        } else {
            unpainted.associateWith { HalfCycleSeed.partner(it, count) }.filterValues { source.frames[it].art != null }
        }
        val stamps = source.parts.map { part ->
            val poses = part.poses.map { it?.image }
            part to PartStamps.place(poses, drafts, source.transparentIndex, loop)
        }
        val rest = unpainted - sources.keys
        val carried = if (settings.carryOver) carried(source, stamps, rest, loop) else emptyMap()
        val stacked = rest.mapNotNull { frame ->
            val placed = stamps.mapNotNull { shown(it.second[frame], source.transparentIndex) }
            stack(source, listOfNotNull(carried[frame]?.image) + placed)?.let { frame to it }
        }.toMap()
        val stamped = rest.filter { frame -> stamps.any { shown(it.second[frame], source.transparentIndex) != null } }
        val images = List(count) { frame ->
            sources[frame]?.let { image(source, source.frames[it], limbs) } ?: stacked[frame]
        }
        val used = sources.values.sorted()
        val report = SeedReport(
            clip,
            count,
            halfCycle = sources.keys.toList(),
            parts = stamped,
            carried = carried.keys.toList(),
            skipped = skipped,
            unmarked = if (limbs == null) emptyList() else used.filter { source.frames[it].near == null },
            faded = ((used + carried.values.map { it.source }).filter { source.frames[it].faded } +
                fadedPoses(stamps, stamped, source.transparentIndex)).distinct().sorted(),
            lost = lost(stamps, rest),
            missing = rest - stacked.keys,
        )
        return SeedResult(images, report)
    }

    /** What carry-over gives a frame: pixels of the painted frame [source]. */
    private class Carried(val source: Int, val image: IndexedRaster)

    /** The carried-over pixels of each of [frames] that gets any, from its nearest painted frame. */
    private fun carried(
        source: SeedSource,
        stamps: List<Pair<SeedPart, List<Stamp?>>>,
        frames: List<Int>,
        loop: Boolean,
    ): Map<Int, Carried> {
        val painted = source.frames.indices.filter { source.frames[it].art != null }
        if (painted.isEmpty()) return emptyMap()
        return frames.mapNotNull { frame ->
            val from = PartStamps.nearest(frame, painted, source.frames.size, loop)
            val covered = stamps.filter { shown(it.second[frame], source.transparentIndex) != null }
                .mapNotNull { it.second[from]?.image }
            val maps = LabelMaps(source.frames[from].draft, source.frames[frame].draft, source.transparentIndex)
            val image = CarryOver.carry(requireNotNull(source.frames[from].art), maps, covered)
            if (isEmpty(image, source.transparentIndex)) null else frame to Carried(from, image)
        }.toMap()
    }

    /** The image of [stamp] when it holds a pixel: one moved off the canvas holds none. */
    private fun shown(stamp: Stamp?, empty: Int): IndexedRaster? = stamp?.image?.takeIf { !isEmpty(it, empty) }

    private fun isEmpty(image: IndexedRaster, empty: Int): Boolean =
        (0 until image.height).all { y -> (0 until image.width).all { image[it, y] == empty } }

    /** The [layers] of one frame laid over each other, the first at the bottom; null when no pixel is set. */
    private fun stack(source: SeedSource, layers: List<IndexedRaster>): IndexedRaster? {
        val empty = source.transparentIndex
        val draft = source.frames.first().draft
        val image = IndexedRaster.of(draft.width, draft.height) { x, y ->
            layers.lastOrNull { it[x, y] != empty }?.get(x, y) ?: empty
        }
        return image.takeIf { !isEmpty(it, empty) }
    }

    /** The pose frames at reduced opacity that were stamped on one of [frames]. */
    private fun fadedPoses(stamps: List<Pair<SeedPart, List<Stamp?>>>, frames: List<Int>, empty: Int): List<Int> =
        stamps.flatMap { (part, placed) ->
            frames.mapNotNull { frame -> placed[frame]?.takeIf { shown(it, empty) != null }?.pose }
                .filter { part.poses[it]?.faded == true }
        }

    private fun lost(stamps: List<Pair<SeedPart, List<Stamp?>>>, frames: List<Int>): List<LostPart> =
        frames.flatMap { frame ->
            stamps.mapNotNull { (part, placed) ->
                placed[frame]?.takeIf { it.image == null }?.let { LostPart(frame, part.name, it.cost) }
            }
        }

    /** The art of [partner] swapped by [limbs], or mirrored without them. */
    private fun image(source: SeedSource, partner: SeedFrame, limbs: LimbSwap?): IndexedRaster {
        val art = requireNotNull(partner.art)
        if (limbs == null) return HalfCycleSeed.flip(art)
        return HalfCycleSeed.swap(art, partner.near, limbs, source.palette, source.transparentIndex)
    }
}
