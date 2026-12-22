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
        val stacked = rest.mapNotNull { frame -> stack(source, stamps.map { it.second[frame] })?.let { frame to it } }
            .toMap()
        val images = List(count) { frame ->
            sources[frame]?.let { image(source, source.frames[it], limbs) } ?: stacked[frame]
        }
        val used = sources.values.sorted()
        val report = SeedReport(
            clip,
            count,
            halfCycle = sources.keys.toList(),
            parts = stacked.keys.toList(),
            skipped = skipped,
            unmarked = if (limbs == null) emptyList() else used.filter { source.frames[it].near == null },
            faded = (used.filter { source.frames[it].faded } + fadedPoses(stamps, stacked.keys)).distinct().sorted(),
            lost = lost(stamps, rest),
            missing = rest - stacked.keys,
        )
        return SeedResult(images, report)
    }

    /** The stamps of one frame laid over each other, the first at the bottom; null when no pixel is set. */
    private fun stack(source: SeedSource, stamps: List<Stamp?>): IndexedRaster? {
        val empty = source.transparentIndex
        val layers = stamps.mapNotNull { it?.image }
        val draft = source.frames.first().draft
        val image = IndexedRaster.of(draft.width, draft.height) { x, y ->
            layers.lastOrNull { it[x, y] != empty }?.get(x, y) ?: empty
        }
        val painted = (0 until image.height).any { y -> (0 until image.width).any { image[it, y] != empty } }
        return image.takeIf { painted }
    }

    /** The pose frames at reduced opacity that were stamped on one of [frames]. */
    private fun fadedPoses(stamps: List<Pair<SeedPart, List<Stamp?>>>, frames: Set<Int>): List<Int> =
        stamps.flatMap { (part, placed) ->
            frames.mapNotNull { frame -> placed[frame]?.takeIf { it.image != null }?.pose }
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
