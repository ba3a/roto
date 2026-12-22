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
     * ramps or the file's palette do not allow is an [IllegalArgumentException]. [borrow], the parts
     * other clips lend, is read only when a frame is left for stamps.
     */
    internal fun seed(
        clip: String,
        source: SeedSource,
        settings: SeedSettings,
        ramps: () -> RampSet,
        loop: Boolean,
        borrow: () -> Borrowed = { Borrowed.NONE },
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
        val rest = unpainted - sources.keys
        // A half-cycle that covers every frame leaves no frame for a borrowed part.
        val borrowed = if (rest.isEmpty()) Borrowed.NONE else borrow()
        // Borrowed parts have no layer here, so they lie under the clip's own.
        val stamps = borrowed.parts.map {
            PlacedPart(it.name, PartStamps.placeBorrowed(it.image, it.draft, drafts, source.transparentIndex))
        } + source.parts.map { part ->
            val poses = part.poses.map { it?.image }
            PlacedPart(
                part.name,
                PartStamps.place(poses, drafts, source.transparentIndex, loop),
                part.poses.indices.filter { part.poses[it]?.faded == true }.toSet(),
            )
        }
        val carried = if (settings.carryOver) carried(source, stamps, rest, loop) else emptyMap()
        val stacked = rest.mapNotNull { frame ->
            val placed = stamps.mapNotNull { shown(it.stamps[frame], source.transparentIndex) }
            stack(source, listOfNotNull(carried[frame]?.image) + placed)?.let { frame to it }
        }.toMap()
        val stamped = rest.filter { frame -> stamps.any { shown(it.stamps[frame], source.transparentIndex) != null } }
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
            borrowed = lent(borrowed.parts, stamps, rest, source.transparentIndex),
            unused = borrowed.skipped,
        )
        return SeedResult(images, report)
    }

    /** The borrowed [parts] as reported; they are first in [stamps]. Faded only when stamped on one of [frames]. */
    private fun lent(parts: List<LentPart>, stamps: List<PlacedPart>, frames: List<Int>, empty: Int) =
        parts.mapIndexed { index, part ->
            val used = frames.any { shown(stamps[index].stamps[it], empty) != null }
            BorrowedPart(part.name, part.from, part.faded && used)
        }

    /** A part's stamp on every frame, with the pose frames drawn at reduced opacity. */
    private class PlacedPart(val name: String, val stamps: List<Stamp?>, val faded: Set<Int> = emptySet())

    /** What carry-over gives a frame: pixels of the painted frame [source]. */
    private class Carried(val source: Int, val image: IndexedRaster)

    /** The carried-over pixels of each of [frames] that gets any, from its nearest painted frame. */
    private fun carried(
        source: SeedSource,
        stamps: List<PlacedPart>,
        frames: List<Int>,
        loop: Boolean,
    ): Map<Int, Carried> {
        val painted = source.frames.indices.filter { source.frames[it].art != null }
        if (painted.isEmpty()) return emptyMap()
        return frames.mapNotNull { frame ->
            val from = PartStamps.nearest(frame, painted, source.frames.size, loop)
            val covered = stamps.filter { shown(it.stamps[frame], source.transparentIndex) != null }
                .mapNotNull { it.stamps[from]?.image }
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
    private fun fadedPoses(stamps: List<PlacedPart>, frames: List<Int>, empty: Int): List<Int> =
        stamps.flatMap { part ->
            frames.mapNotNull { frame -> part.stamps[frame]?.takeIf { shown(it, empty) != null }?.pose }
                .filter { it in part.faded }
        }

    private fun lost(stamps: List<PlacedPart>, frames: List<Int>): List<LostPart> = frames.flatMap { frame ->
        stamps.mapNotNull { part ->
            part.stamps[frame]?.takeIf { it.image == null }?.let { LostPart(frame, part.name, it.cost) }
        }
    }

    /** The art of [partner] swapped by [limbs], or mirrored without them. */
    private fun image(source: SeedSource, partner: SeedFrame, limbs: LimbSwap?): IndexedRaster {
        val art = requireNotNull(partner.art)
        if (limbs == null) return HalfCycleSeed.flip(art)
        return HalfCycleSeed.swap(art, partner.near, limbs, source.palette, source.transparentIndex)
    }
}
