package com.roto.core.export

import com.roto.core.ase.AseCodec
import com.roto.core.image.Raster
import com.roto.core.io.AtomicFile
import com.roto.core.model.ModelRepository
import com.roto.core.palette.Palette
import com.roto.core.palette.PaletteCodec
import com.roto.core.palette.PaletteQuantiser
import com.roto.core.palette.ProjectPalette
import com.roto.core.process.ProcessRunner
import com.roto.core.process.SystemProcessRunner
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.project.Project
import com.roto.core.publish.BaseProfile
import com.roto.core.publish.Mirror
import com.roto.core.review.Flipbook
import com.roto.core.review.FlipbookFrame
import com.roto.core.review.FlipbookSource
import com.roto.core.variant.RampSwap
import com.roto.core.video.Ffmpeg
import com.roto.core.video.VideoToolException
import java.nio.file.Files
import java.nio.file.Path

private const val DRAFT_SUFFIX = "_draft"
private const val MODEL_SUFFIX = "_model"

/**
 * Exports a clip or a model of a profile of [project] as one animated file in the profile's exports
 * folder. A clip's frames are the flipbook's: art where painted, else draft, else reference, flipped
 * when mirrored and retimed as a publish would. A variant exports its base's clip with the ramp swaps
 * applied. A model's frames are its stored ones, unchanged.
 *
 * A source that cannot be exported as asked (no handoff, no model, a retime beyond its frames, a facing
 * it cannot be mirrored into, a result too large) fails with an [IllegalArgumentException]; a file that
 * cannot be read or written, with an [java.io.IOException]. A format written through `ffmpeg`, run by
 * [runner], is refused with a [VideoToolException] when [unavailableReason] says so.
 */
class AnimationExporter(private val project: Project, private val runner: ProcessRunner = SystemProcessRunner) {

    private val ffmpeg = Ffmpeg(runner)

    /** Why [format] cannot be written on this machine, or null when it can. `ffmpeg` is asked once. */
    fun unavailableReason(format: AnimationFormat): String? =
        if (format.needsFfmpeg) ffmpeg.webpUnavailable else null

    /**
     * The clips [profile], with the id [profileId] and stored in [folder], exports when none is named: its
     * filmed clips, or for a variant those of its [base], none of them mirrored.
     */
    fun filmed(
        profileId: String,
        profile: Profile,
        folder: ProfileFolder,
        base: BaseProfile? = null,
    ): List<ClipExport> {
        val owner = owner(profile, folder, base)
        return owner.profile.clips.map { ClipExport(profileId, profile, folder, it, base = base) }
    }

    /**
     * The export called [name] (`<action>_<facing>`) among the [filmed] ones: the filmed clip of that id, else
     * the mirrored facing of a clip that opted in to mirroring; null when there is neither.
     */
    fun named(name: String, filmed: List<ClipExport>): ClipExport? =
        filmed.firstOrNull { it.clip.id == name }
            ?: filmed.filter { it.clip.mirror }.firstOrNull { mirrorName(it) == name }?.mirrored()

    /**
     * Why [source] cannot be read yet: a clip without the handoff an export reads, or a model that is not
     * stored; null when it can be read.
     */
    fun missing(source: ExportSource): String? = when (source) {
        is ClipExport -> {
            val handoff = owner(source.profile, source.folder, source.base).folder.handoffFile(source.clip)
            val ownerId = source.profile.variant?.base ?: source.profileId
            if (Files.exists(handoff)) null else "${source.clip.id} of $ownerId has no handoff yet; render it first"
        }
        is ModelExport ->
            if (ModelRepository(source.folder).exists(source.key)) null else "There is no model ${source.key}"
    }

    /** The frames [source] would export as they stand now, and how many of them are painted. */
    fun read(source: ExportSource): ExportContent {
        missing(source)?.let { throw IllegalArgumentException(it) }
        return when (source) {
            is ClipExport -> readClip(source)
            is ModelExport -> readModel(source)
        }
    }

    private fun readModel(source: ModelExport): ExportContent {
        val model = ModelRepository(source.folder).load(source.key)
        val frames = model.frames.map { ExportFrame(it.raster, it.durationMs) }
        return ExportContent(ExportFrames("${model.key}$MODEL_SUFFIX", model.loop, frames), painted = frames.size)
    }

    private fun readClip(source: ClipExport): ExportContent {
        val variant = source.profile.variant
        val owner = owner(source.profile, source.folder, source.base)
        val clip = source.clip
        val facing = if (source.mirrored) mirrorFacing(owner, source) else clip.facing
        val handoff = owner.folder.handoffFile(clip)
        val shown = Flipbook.of(AseCodec.read(handoff), clip.id, clip.loop, source.mirrored)
        val retimed = try {
            shown.retimed(clip.retime)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("${clip.id}: ${e.message}", e)
        }
        val recolour: (Raster) -> Raster = if (variant == null) {
            { it }
        } else {
            val colours = ProjectPalette.load(project)
            RampSwap(colours.ramps, variant.swaps, variant.outline)::apply
        }
        return content("${clip.action}_$facing", retimed.loop, retimed.frames, recolour)
    }

    /** What a background of [colour] becomes, or null when there is none or the palette holds it. */
    fun mapping(colour: Int?): BackgroundMapping? = mapping(colour, palette())

    /**
     * Writes [source] as [options] ask, replacing an earlier export of the same name. A background
     * outside the project palette is mapped to the nearest palette colour.
     */
    fun export(source: ExportSource, options: AnimationOptions): ExportResult {
        unavailableReason(options.format)?.let { throw VideoToolException(it) }
        val content = read(source)
        val palette = palette()
        val mapped = mapping(options.background, palette)
        val used = if (mapped == null) options else options.copy(background = mapped.used)
        val bytes = encoder(used.format, palette).encode(content.frames, used)
        val suffix = if (content.isDraft) DRAFT_SUFFIX else ""
        val file = source.folder.exportsFolder.resolve("${content.frames.name}$suffix.${used.format.extension}")
        AtomicFile.write(file) { it.write(bytes) }
        return ExportResult(file, content.painted, content.total, mapped)
    }

    private fun content(
        name: String,
        loop: Boolean,
        shown: List<FlipbookFrame>,
        recolour: (Raster) -> Raster,
    ): ExportContent {
        val frames = shown.map { ExportFrame(recolour(it.image), it.durationMs) }
        return ExportContent(ExportFrames(name, loop, frames), shown.count { it.source == FlipbookSource.Art })
    }

    /** The profile whose clips and handoffs an export of [profile] reads. */
    private fun owner(profile: Profile, folder: ProfileFolder, base: BaseProfile?): BaseProfile {
        val variant = profile.variant ?: return BaseProfile(profile, folder)
        return requireNotNull(base) { "Variant of '${variant.base}' needs its base profile to export" }
    }

    private fun mirrorName(source: ClipExport): String? {
        val owner = owner(source.profile, source.folder, source.base)
        return Mirror.target(project.config, owner.profile, source.clip)?.let { "${source.clip.action}_$it" }
    }

    private fun mirrorFacing(owner: BaseProfile, source: ClipExport): String =
        requireNotNull(Mirror.target(project.config, owner.profile, source.clip)) {
            "${source.clip.id} cannot be mirrored: roto.json pairs ${source.clip.facing} with no facing, " +
                "or the paired facing is filmed itself"
        }

    private fun palette(): Palette = PaletteCodec.read(project.paletteFile)

    private fun mapping(colour: Int?, palette: Palette): BackgroundMapping? =
        colour?.takeIf { it !in palette }?.let { BackgroundMapping(it, PaletteQuantiser.nearest(it, palette)) }

    private fun encoder(format: AnimationFormat, palette: Palette): AnimationEncoder = when (format) {
        AnimationFormat.GIF -> GifEncoder(palette)
        AnimationFormat.APNG -> ApngEncoder()
        AnimationFormat.WEBP -> WebpEncoder(runner)
        AnimationFormat.ASE -> AseEncoder(palette)
    }
}
