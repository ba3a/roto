package com.roto.core.publish

import com.roto.core.ase.AseSprite
import com.roto.core.palette.ProjectPalette
import com.roto.core.profile.Clip
import com.roto.core.project.Project
import com.roto.core.variant.RampSwap
import com.roto.core.variant.VariantOf

/**
 * The frames a clip publishes: its handoff's art, retimed by the clip's [Retime][Clip.retime], and for
 * a mirrored facing then flipped. [Publisher] writes these and the coverage reader compares against
 * them, so the two cannot disagree about what a publish holds.
 */
object PublishedFrames {

    /** The frames of the filmed facing of [clip], whose handoff is [sprite]. */
    fun of(clip: Clip, sprite: AseSprite): List<ArtFrame> =
        clip.retime.apply(ArtFrames.read(sprite, clip.id), clip.id)

    /** What a [variant] of [project] does to its base's retimed frames before they are mirrored: its swaps. */
    fun recolouring(project: Project, variant: VariantOf): (List<ArtFrame>) -> List<ArtFrame> {
        val swap = ProjectPalette.load(project).let { RampSwap(it.ramps, variant.swaps, variant.outline) }
        return { frames -> frames.map { ArtFrame(swap.apply(it.image), it.durationMs) } }
    }

    /** [frames] as the mirrored facing publishes them: flipped, with the same durations. */
    fun mirrored(frames: List<ArtFrame>): List<ArtFrame> =
        frames.map { ArtFrame(Mirror.flip(it.image), it.durationMs) }
}
