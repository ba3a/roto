package com.roto.core.render

import com.roto.core.cache.StageCache
import com.roto.core.handoff.HandoffWriter
import com.roto.core.model.ModelRepository
import com.roto.core.palette.ProjectPalette
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.project.Project
import com.roto.core.video.Ffmpeg
import java.nio.file.Path

/**
 * Renders a profile's clips into their handoffs: each clip runs through its [ClipPipeline] against
 * the profile's cache, and its handoff is written by [HandoffWriter], which keeps whatever the artist
 * has painted. A clip whose stages are all cached renders without decoding or computing anything.
 *
 * Clips render in order and the first that cannot stops the render; handoffs already written stay.
 * A failed render returns no [Report][ProfileRenderer.Report], so what a written clip has to say is told
 * through `onClipDone` as soon as it is written.
 */
class ProfileRenderer(private val project: Project, private val ffmpeg: Ffmpeg = Ffmpeg()) {

    /**
     * What a render did: every handoff [files] it wrote, in clip order, and its [notes].
     *
     * @property files the handoff files written, in clip order
     * @property notes what was removed from a handoff, each note naming its clip
     */
    class Report(val files: List<Path>, val notes: List<String> = emptyList())

    /**
     * One clip's handoff, just written.
     *
     * @property done how many of the clips are written
     * @property total how many clips the render takes
     * @property file the handoff file
     * @property notes what was removed from it, each note naming the clip
     */
    class ClipRendered(val done: Int, val total: Int, val file: Path, val notes: List<String>)

    /**
     * Renders [clips] — all of [profile]'s unless told otherwise — of the profile stored in [folder].
     * [onClipDone] is told of each handoff after it is written.
     */
    fun render(
        profile: Profile,
        folder: ProfileFolder,
        clips: List<Clip> = profile.clips,
        onClipDone: (ClipRendered) -> Unit = {},
    ): Report {
        if (clips.isEmpty()) throw RenderException("There is nothing to render; the profile has no clips yet")
        val drawing = Drawing(project.config.canvas, ProjectPalette.load(project), profile.scale)
        val cache = StageCache(folder.cacheFolder)
        val notes = mutableListOf<String>()
        val written = clips.mapIndexed { index, clip ->
            val footage = ClipFootage(ffmpeg, cache, folder, clip)
            val pipeline = ClipPipeline(ClipMasking(footage, cache, clip), cache, drawing, ModelRepository(folder))
            val render = try {
                pipeline.handoff()
            } catch (e: IllegalArgumentException) {
                throw RenderException("${clip.id}: ${e.message}", e)
            }
            folder.handoffFile(clip).also {
                val removed = HandoffWriter.write(it, render).map { note -> "${clip.id}: $note" }
                notes += removed
                onClipDone(ClipRendered(index + 1, clips.size, it, removed))
            }
        }
        return Report(written, notes)
    }
}
