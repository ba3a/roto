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
        val images = List(count) { frame -> sources[frame]?.let { image(source, source.frames[it], limbs) } }
        val used = sources.values.sorted()
        val report = SeedReport(
            clip,
            count,
            halfCycle = sources.keys.toList(),
            skipped = skipped,
            unmarked = if (limbs == null) emptyList() else used.filter { source.frames[it].near == null },
            faded = used.filter { source.frames[it].faded },
            missing = unpainted - sources.keys,
        )
        return SeedResult(images, report)
    }

    /** The art of [partner] swapped by [limbs], or mirrored without them. */
    private fun image(source: SeedSource, partner: SeedFrame, limbs: LimbSwap?): IndexedRaster {
        val art = requireNotNull(partner.art)
        if (limbs == null) return HalfCycleSeed.flip(art)
        return HalfCycleSeed.swap(art, partner.near, limbs, source.palette, source.transparentIndex)
    }
}
