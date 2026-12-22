package com.roto.core.profile

import com.roto.core.cycle.CycleAnalysis
import com.roto.core.cycle.CycleSettings
import com.roto.core.cycle.KeyFrames
import com.roto.core.draft.DraftSettings
import com.roto.core.framebox.ScaleSettings
import com.roto.core.mask.BrushStroke
import com.roto.core.mask.MaskSettings
import com.roto.core.publish.Retime
import com.roto.core.seed.SeedSettings
import com.roto.core.shade.ShadeSettings
import com.roto.core.template.RelativePath
import com.roto.core.template.SafeName
import com.roto.core.framebox.DepthSettings
import com.roto.core.track.RootSettings
import com.roto.core.variant.VariantOf
import com.roto.core.zone.ZoneSettings
import kotlinx.serialization.Serializable

/**
 * One character (or prop) of a consuming project: the clips filmed for it, the palette ramps it
 * uses, and the [scale] it is drawn at once the artist has marked it. Stored as `profile.json` in
 * the profile's library folder; the folder name is the profile id, so the id is not repeated inside
 * the file. Validated on construction, including that every zone of every clip uses one of [ramps].
 *
 * Clips are listed in the order the artist added them. At most one clip exists per action and
 * facing; their ids must differ even ignoring case, because each names a handoff file and Windows
 * and macOS file systems ignore case.
 *
 * @property ramps the names of the project ramps the profile's zones may use
 * @property scale how big the figure is drawn, or null until the artist has marked it
 * @property clips the clips filmed for the profile, in the order added
 * @property variant the profile this one recolours, or null; a variant has no clips of its own
 */
@Serializable
data class Profile(
    val ramps: List<String> = emptyList(),
    val scale: ScaleSettings? = null,
    val clips: List<Clip> = emptyList(),
    val variant: VariantOf? = null,
) {
    init {
        require(variant == null || clips.isEmpty()) {
            "A profile is a variant of '${variant?.base}' or has its own clips, not both"
        }
        ramps.forEach { require(it.isNotBlank()) { "ramps must not hold a blank name" } }
        require(ramps.toSet().size == ramps.size) { "ramps lists a ramp twice: $ramps" }
        clips.groupBy { it.id.lowercase() }.values.firstOrNull { it.size > 1 }?.let { duplicates ->
            throw IllegalArgumentException("Profile has more than one clip for ${duplicates.first().id}")
        }
        clips.forEach { clip ->
            clip.zoning.zones.firstOrNull { it.ramp !in ramps }?.let { zone ->
                throw IllegalArgumentException(
                    "Zone '${zone.name}' of ${clip.id} uses ramp '${zone.ramp}', " +
                        "which is not one of the profile's ramps $ramps",
                )
            }
        }
    }

    /** The clip for [action] facing [facing], or null when none has been set up. */
    fun clip(action: String, facing: String): Clip? = clips.firstOrNull { it.action == action && it.facing == facing }

    /** This profile with [clip] in place of the one for its action and facing, or added last if there is none. */
    fun withClip(clip: Clip): Profile =
        if (clip(clip.action, clip.facing) == null) {
            copy(clips = clips + clip)
        } else {
            copy(clips = clips.map { if (it.id == clip.id) clip else it })
        }
}

/**
 * One action filmed from one facing: a [trim]med range of a [source] video in the profile's
 * `sources/` folder, or, with no [trim], a still: the one frame of a [source] photo, which needs a
 * photo of the empty wall as its [plate] and runs through every stage the same way. [plate] says where
 * its empty background comes from, [mask] how its figure is told apart from it, [root] how the figure
 * is tracked and held still, and [cycle] how its key frames are proposed; [markers], once the artist
 * has set them, replace that proposal as [KeyFrames] boundaries. [fixes] are the artist's brush strokes
 * on the masks of key frames. [zoning] splits the figure into zones, each shaded with one of the
 * profile's ramps across the lightness range [shading] sets, then finished as [draft] says.
 * [loop] says whether the published animation repeats; [mirror] opts this clip in to also being
 * published, mirrored, as the facing `roto.json` pairs it with; [model] names the profile's model clip
 * it follows, if any. [seed] says how `roto seed` proposes art for unpainted frames.
 *
 * [action] and [facing] come from the project's `roto.json`. They are not checked against it here,
 * so a profile still loads after the project renames an action; publishing such a clip fails instead.
 *
 * @property action the action filmed, one of the project's
 * @property facing the facing filmed, one of the project's
 * @property source the video or photo among the profile's sources
 * @property trim the part of the video used, or null for a still
 * @property plate where the clean plate comes from
 * @property mask how the figure is told apart from the plate
 * @property root how the figure is tracked and held still
 * @property depth whether the figure is kept one size while it walks toward or away from the camera
 * @property cycle how the cycle is found and key frames proposed
 * @property markers the artist's key-frame boundaries, or null while the proposal stands
 * @property fixes the artist's brush strokes on key frames' masks
 * @property zoning the zones and the artist's strokes over them
 * @property shading the lightness range of each zone
 * @property draft how the draft is finished
 * @property loop whether the published animation repeats
 * @property mirror whether the clip is also published mirrored, as the facing paired with it
 * @property model the key of the profile's model clip this clip follows, or null for none
 * @property retime how the finished art is sped up, slowed or thinned when published
 * @property godotSpeed the frames per second the artist chose for a Godot animation whose own speed is not
 * whole, or null for the rounded suggestion
 * @property seed how art is proposed for the frames of the handoff that have none
 */
@Serializable
data class Clip(
    val action: String,
    val facing: String,
    val source: String,
    val trim: TimeRange?,
    val plate: PlateSource = PlateSource.ClipMedian,
    val mask: MaskSettings = MaskSettings(),
    val root: RootSettings = RootSettings(),
    val depth: DepthSettings = DepthSettings(),
    val cycle: CycleSettings = CycleSettings(),
    val markers: List<Int>? = null,
    val fixes: List<BrushStroke> = emptyList(),
    val zoning: ZoneSettings = ZoneSettings(),
    val shading: ShadeSettings = ShadeSettings(),
    val draft: DraftSettings = DraftSettings(),
    val loop: Boolean = true,
    val mirror: Boolean = false,
    val model: String? = null,
    val retime: Retime = Retime(),
    val godotSpeed: Int? = null,
    val seed: SeedSettings = SeedSettings(),
) {
    /** `<action>_<facing>`: names the clip's handoff file and its published manifest's source clip. */
    val id: String get() = "${action}_$facing"

    /** Whether [source] is a photo rather than a video to cut. */
    val isStill: Boolean get() = trim == null

    init {
        SafeName.validate(action, "action")
        SafeName.validate(facing, "facing")
        RelativePath.validate(source, "source")
        require(!isStill || plate is PlateSource.Photo) { "The still $id needs a photo of the empty wall as its plate" }
        model?.let { SafeName.validate(it, "model") }
        markers?.let { KeyFrames(it) }
        require(godotSpeed == null || godotSpeed >= 1) { "Clip $id has a Godot speed of $godotSpeed, below 1" }
        require(retime.negativeKeep == null) {
            "Clip $id keeps frame ${retime.negativeKeep}, which is before the first"
        }
    }

    /** The key frames drawn: the artist's [markers] when set, otherwise the cycle stage's [proposal]. */
    fun keyFrames(proposal: () -> CycleAnalysis): KeyFrames = markers?.let { KeyFrames(it) } ?: proposal().keyFrames

    /** Whether anything here counts frames of the clip, which a [recut] would lose. */
    val hasFrameWork: Boolean get() = markers != null || fixes.isNotEmpty() || zoning.zones.isNotEmpty()

    /**
     * This clip cut from [source] over [trim] instead. [markers], [fixes] and [zoning] samples count
     * frames of the clip, so a new cut leaves them pointing at other pictures and they are dropped; a
     * plate marked in another video goes too. Every other setting stays, except that a still's [loop]
     * says nothing of a video, and an unchanged cut changes nothing.
     */
    fun recut(source: String, trim: TimeRange): Clip {
        if (source == this.source && trim == this.trim) return this
        return withoutFrameWork().copy(
            source = source,
            trim = trim,
            plate = if (source == this.source) plate else PlateSource.ClipMedian,
            loop = loop || isStill,
        )
    }

    /** This clip as the still [source] against the photo of the empty [wall]; like [recut], it drops its frame work. */
    fun reshot(source: String, wall: String): Clip =
        withoutFrameWork().copy(source = source, trim = null, plate = PlateSource.Photo(wall), loop = false)

    private fun withoutFrameWork(): Clip =
        copy(markers = null, fixes = emptyList(), zoning = zoning.copy(zones = emptyList(), fixes = emptyList()))

    /** Creation of stills. */
    companion object {
        /** A still of the photo [source] against the photo of the empty [wall]. One frame has nothing to repeat. */
        fun still(action: String, facing: String, source: String, wall: String): Clip =
            Clip(action, facing, source, trim = null, plate = PlateSource.Photo(wall), loop = false)
    }
}

/**
 * A half-open range of a video's timeline, [startMs] inclusive to [endMs] exclusive.
 *
 * @property startMs the first millisecond of the range, inclusive
 * @property endMs the end of the range, exclusive
 */
@Serializable
data class TimeRange(val startMs: Long, val endMs: Long) {
    init {
        require(startMs >= 0) { "Range must not start before 0 ms, started at $startMs" }
        require(endMs > startMs) { "Range must end after it starts: $startMs..$endMs ms" }
    }

    /** The length of the range in milliseconds. */
    val durationMs: Long get() = endMs - startMs
}
