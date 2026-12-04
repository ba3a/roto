package com.roto.core.export

import com.roto.core.ase.AseCodec
import com.roto.core.image.Raster
import com.roto.core.io.AtomicFile
import com.roto.core.palette.Palette
import com.roto.core.palette.PaletteCodec
import com.roto.core.palette.PaletteQuantiser
import com.roto.core.palette.ProjectPalette
import com.roto.core.project.Project
import com.roto.core.publish.BaseProfile
import com.roto.core.publish.Publisher
import com.roto.core.review.Flipbook
import com.roto.core.review.FlipbookFrame
import com.roto.core.review.FlipbookSource
import com.roto.core.variant.RampSwap
import java.nio.file.Files
import java.nio.file.Path

private const val DRAFT_SUFFIX = "_draft"

/**
 * Exports a clip of a profile of [project] as one animated file in the profile's exports folder. The
 * frames are the flipbook's: art where painted, else draft, else reference, flipped when mirrored and
 * retimed as a publish would. A variant exports its base's clip with the ramp swaps applied.
 *
 * A clip that cannot be exported as asked (no handoff, a retime beyond its frames, a facing it cannot
 * be mirrored into, a result too large) fails with an [IllegalArgumentException]; a file that cannot
 * be read or written, with an [java.io.IOException].
 */
class AnimationExporter(private val project: Project) {

    /** The frames [source] would export as they stand now, and how many of them are painted. */
    fun read(source: ExportSource): ExportContent {
        val variant = source.profile.variant
        val owner = if (variant == null) {
            BaseProfile(source.profile, source.folder)
        } else {
            requireNotNull(source.base) { "Variant of '${variant.base}' needs its base profile to export" }
        }
        val ownerId = variant?.base ?: source.profileId
        val clip = source.clip
        val facing = if (source.mirrored) mirrorFacing(owner, source) else clip.facing
        val handoff = owner.folder.handoffFile(clip)
        require(Files.exists(handoff)) { "${clip.id} of $ownerId has no handoff yet; render it first" }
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

    private fun mirrorFacing(owner: BaseProfile, source: ExportSource): String =
        requireNotNull(Publisher(project).mirrorTarget(owner.profile, source.clip)) {
            "${source.clip.id} cannot be mirrored: roto.json pairs ${source.clip.facing} with no facing, " +
                "or the paired facing is filmed itself"
        }

    private fun palette(): Palette = PaletteCodec.read(project.paletteFile)

    private fun mapping(colour: Int?, palette: Palette): BackgroundMapping? =
        colour?.takeIf { it !in palette }?.let { BackgroundMapping(it, PaletteQuantiser.nearest(it, palette)) }

    private fun encoder(format: AnimationFormat, palette: Palette): AnimationEncoder = when (format) {
        AnimationFormat.GIF -> GifEncoder(palette)
        AnimationFormat.APNG -> ApngEncoder()
    }
}
