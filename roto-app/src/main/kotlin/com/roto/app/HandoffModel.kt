package com.roto.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roto.core.ase.AseCodec
import com.roto.core.export.AnimationExporter
import com.roto.core.export.ClipExport
import com.roto.core.export.GodotSpeed
import com.roto.core.model.ModelClip
import com.roto.core.model.ModelException
import com.roto.core.model.ModelRepository
import com.roto.core.palette.ProjectPalette
import com.roto.core.process.ProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.project.Project
import com.roto.core.publish.ArtFrames
import com.roto.core.publish.ArtProgress
import com.roto.core.publish.Mirror
import com.roto.core.publish.Publisher
import com.roto.core.render.ProfileRenderer
import com.roto.core.review.ArtLint
import com.roto.core.review.Flipbook
import com.roto.core.review.LintContexts
import com.roto.core.review.LintReport
import com.roto.core.seed.ClipSeeder
import com.roto.core.seed.HalfCycle
import com.roto.core.seed.LimbPair
import com.roto.core.seed.SeedSettings
import java.io.IOException
import java.nio.file.Path
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Why nothing can be played, edited or exported before a render. */
internal const val RENDER_FIRST = "Render the clip first"

/**
 * The way the second half of a walk is seeded, as the artist picks it.
 *
 * @property label the choice as the screen names it
 * @property way what the profile stores for it
 */
enum class HalfCycleChoice(val label: String, val way: HalfCycle?) {
    /** No half-cycle seed. */
    OFF("Off", null),

    /** Near and far limb colours change places. */
    SWAP("Swap", HalfCycle.SWAP),

    /** The art is mirrored. */
    FLIP("Flip", HalfCycle.FLIP),
}

/** The near and far ramps the two choices of a swap start on; the same ramp when [ramps] has only one. */
internal fun firstPair(ramps: List<String>): Pair<String, String> {
    val near = ramps.firstOrNull().orEmpty()
    return near to (ramps.getOrNull(1) ?: near)
}

/** Why the ramps [near] and [far] cannot be added to a swap that has [pairs], or null when they can. */
internal fun pairBlocked(near: String, far: String, pairs: List<LimbPair>): String? = when {
    near.isEmpty() || far.isEmpty() -> "The project has no ramps"
    near == far -> "Choose two different ramps"
    LimbPair(near, far) in pairs -> "The pair is already added"
    else -> null
}

/**
 * What the last seed of a clip said: its report, or why it was not made. A change to the shortcuts that
 * was not saved is told the same way.
 *
 * @property clipId the id of the clip
 * @property text the report, or the reason
 * @property failed whether [text] is a failure
 */
data class SeedOutcome(val clipId: String, val text: String, val failed: Boolean = false)

/**
 * One clip on the panel: how far its [art] has come, the facing it [mirrorsInto], if it may be mirrored,
 * the [godotSpeed] to ask the artist for, if the project needs one, and whether it [hasPart] to stamp.
 * The part may be its own or another clip's.
 *
 * @property clip the clip
 * @property art how far its handoff has been painted
 * @property mirrorsInto the facing it may be mirrored into, or null
 * @property godotSpeed the stored or suggested Godot speed, or null when there is nothing to ask
 * @property hasPart whether a drawn part is there to stamp; read only while nothing is painted
 */
data class HandoffClip(
    val clip: Clip,
    val art: ArtProgress,
    val mirrorsInto: String?,
    val godotSpeed: Int? = null,
    val hasPart: Boolean = false,
) {
    /** Why the flipbook and the editor cannot open, or null when they can: the clip has no handoff yet. */
    val notRendered: String? get() = if (art == ArtProgress.NoHandoff) RENDER_FIRST else null

    /** Why the clip cannot be seeded, or null when it can: a readable handoff with painted art or a part. */
    val notSeedable: String?
        get() = when (art) {
            ArtProgress.NoHandoff -> RENDER_FIRST
            is ArtProgress.Painted -> if (art.painted == 0 && !hasPart) "Paint a frame or a part first" else null
            is ArtProgress.Unreadable -> art.reason
        }
}

/**
 * A Godot speed that was not saved.
 *
 * @property clipId the id of the clip it was typed for
 * @property message why it was refused
 */
data class RefusedSpeed(val clipId: String, val message: String)

/**
 * What the handoff panel shows: the profile's [clips], what is [running], if anything, a [report] on
 * the last thing done, and a [message] about the last thing that went wrong. While a render runs,
 * [progress] says how far it has come. After a publish, [publishedFolder] is where its files went.
 *
 * @property clips the profile's clips
 * @property running what is being done, if anything
 * @property progress how far the running job has come, with the time left once known, or null
 * @property report a report on the last thing done
 * @property message the last thing that went wrong
 * @property publishedFolder the folder the last publish wrote into, or null
 * @property refusedSpeed the last typed Godot speed, if it was refused
 * @property ramps the names of the project's ramps, to pair for a swap
 * @property seeded what the last seed said, or null
 */
data class HandoffState(
    val clips: List<HandoffClip> = emptyList(),
    val running: String? = null,
    val progress: String? = null,
    val report: String? = null,
    val message: String? = null,
    val publishedFolder: Path? = null,
    val refusedSpeed: RefusedSpeed? = null,
    val ramps: List<String> = emptyList(),
    val seeded: SeedOutcome? = null,
) {
    /** The clips a publish takes: those with art on every frame. */
    val finished: List<Clip> get() = clips.filter { it.art.finished }.map { it.clip }

    /** Why a render, an edit or a mirror change must wait, or null when none must: a job is running. */
    val busy: String? get() = if (running != null) "Wait for the running job to finish" else null

    /** Why the publish must wait, or null when it need not: a job runs, or no clip is finished. */
    val publishBlocked: String?
        get() = busy ?: if (finished.isEmpty()) "Paint every frame of a clip first" else null
}

/**
 * The handoff panel's state and what can be done to it: render clips into their handoffs, open one
 * in the artist's [editor], seed its unpainted frames, choose its shortcuts, opt a clip in to mirroring,
 * and publish whatever is finished. A publish
 * can be repeated freely, so it takes the clips that are done and leaves the rest for later. The
 * handoffs are the artist's to change at any time, so [refresh] reads them again. The export of the
 * watched clip keeps its scale in [exportMemory]. Every rule is `roto-core`'s, and work runs off the
 * UI thread. Rendering is timed with [clock] for the time left.
 */
class HandoffModel(
    private val target: ClipTarget,
    private val project: Project,
    private val editor: Editor,
    runner: ProcessRunner,
    private val exportMemory: ExportMemory,
    private val clock: TimeSource = TimeSource.Monotonic,
    private val folderOpener: Editor = SystemEditor,
) {
    private val folder = target.repository.folder(target.profileId)
    private val publisher = Publisher(project, target.repository, runner)
    private val reveal = RevealInFolder(runner)
    // One for every watched clip, so ffmpeg is asked only once what it can write.
    private val exporter = AnimationExporter(project, runner)
    private var renderStart: TimeMark = clock.markNow()

    /** What the panel shows. */
    var state by mutableStateOf(HandoffState())
        private set

    /** The id of the profile being handed off. */
    val profileId: String get() = target.profileId

    /** The clip being played, or null. */
    var watched: Clip? by mutableStateOf(null)
        private set

    /** The player of [watched], or null. */
    var flipbook: FlipbookModel? by mutableStateOf(null)
        private set

    /** The lint of [watched], or null. */
    var lint: LintModel? by mutableStateOf(null)
        private set

    /** The retime section of [watched], or null. */
    var retiming: RetimeModel? by mutableStateOf(null)
        private set

    /** The export of [watched], as the player shows it, or null. */
    var exporting: ExportModel? by mutableStateOf(null)
        private set

    /** Whether the player shows the clip flipped, as its mirrored publish would. */
    var watchedMirrored: Boolean by mutableStateOf(false)
        private set

    /** The colours the project's ramps hold, in ramp order: what the player may draw behind a frame. */
    var rampColours: List<Int> by mutableStateOf(emptyList())
        private set

    /**
     * Plays [clip]'s handoff, flipped when [mirrored], with the clip's model as its ghost if it has one.
     * The handoff is read again here, so a save in the editor shows on the next call.
     */
    suspend fun watch(clip: Clip, mirrored: Boolean = false) {
        val kept = flipbook?.takeIf { watched?.id == clip.id }
        val player = kept ?: working {
            rampColours = ProjectPalette.load(project).ramps.ramps.flatMap { it.colors }
            FlipbookModel(ghostOf(clip))
        } ?: return
        val export = exporting?.takeIf { kept != null && watchedMirrored == mirrored } ?: exportOf(clip.id, mirrored)
        exporting = export
        watched = clip
        watchedMirrored = mirrored
        flipbook = player
        val linting = LintModel(player, mirrored)
        lint = linting
        player.open { Flipbook.of(AseCodec.read(folder.handoffFile(clip)), clip.id, clip.loop, mirrored) }
        linting.run { lintOf(clip) }
        retiming = retiming?.takeIf { it.clip.id == clip.id } ?: retimeOf(clip)
        export.refresh()
    }

    /** The export of the clip [clipId], read from the profile each time so that it takes the stored retime. */
    private fun exportOf(clipId: String, mirrored: Boolean): ExportModel {
        val source = {
            val profile = load()
            val clip = requireNotNull(profile.clips.firstOrNull { it.id == clipId }) {
                "$clipId is no longer in the profile"
            }
            ClipExport(target.profileId, profile, folder, clip, mirrored)
        }
        return ExportModel(project, exporter, source, exportMemory, reveal)
    }

    /** The retime section for [clip], or null when its handoff cannot be read: the player says why. */
    private suspend fun retimeOf(clip: Clip): RetimeModel? {
        val base = offUiThread({}) { Flipbook.of(AseCodec.read(folder.handoffFile(clip)), clip.id, clip.loop) }
        return base?.let { RetimeModel(target, clip, it) }
    }

    /** Stores the retime being edited for the watched clip, so the next publish uses it. */
    suspend fun saveRetime() {
        val section = retiming ?: return
        state = state.copy(message = null)
        if (section.save { state = state.copy(message = it) } == null) return
        exporting?.refresh()
        refresh()
    }

    /** Lints the art of [clip]'s handoff as it stands on disk, never writing to it. */
    private fun lintOf(clip: Clip): LintReport {
        val sprite = AseCodec.read(folder.handoffFile(clip))
        val context = LintContexts.of(project, clip, ModelRepository(folder), sprite.frames.map { it.durationMs })
        return ArtLint.run(ArtFrames.readPartial(sprite, clip.id), context)
    }

    /** The clip's chosen model, or null when it has none or the model cannot be read: the ghost stays off. */
    private fun ghostOf(clip: Clip): ModelClip? {
        val key = clip.model ?: return null
        return try {
            ModelRepository(folder).load(key)
        } catch (_: ModelException) {
            null
        }
    }

    /** Stops playing; the player goes. */
    fun stopWatching() {
        watched = null
        flipbook = null
        lint = null
        retiming = null
        exporting = null
    }

    /** Reads the profile and every handoff again. */
    suspend fun refresh() {
        val clips = working {
            val profile = load()
            profile.clips.map { clip ->
                val art = ArtProgress.of(folder.handoffFile(clip), clip.id)
                val mirrorsInto = Mirror.target(project.config, profile, clip)
                HandoffClip(clip, art, mirrorsInto, godotSpeedOf(clip, art), hasPartOf(profile, clip, art))
            }
        }
        if (clips != null) state = state.copy(clips = clips)
        val ramps = working { ProjectPalette.load(project).ramps.ramps.map { it.name } }
        if (ramps != null) state = state.copy(ramps = ramps)
    }

    /** Whether a clip with nothing painted has a part to seed from. */
    private fun hasPartOf(profile: Profile, clip: Clip, art: ArtProgress): Boolean =
        art is ArtProgress.Painted && art.painted == 0 && ClipSeeder(project).hasPart(profile, folder, clip)

    /** The Godot speed to ask for; a clip whose handoff or retime a publish would refuse has none. */
    private fun godotSpeedOf(clip: Clip, art: ArtProgress): Int? {
        if (art !is ArtProgress.Painted) return null
        return try {
            GodotSpeed.ask(project.config.formats, clip, folder.handoffFile(clip))
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Stores [text] as the Godot speed of [clip], so the next publish uses it. A text that is no speed is
     * not saved, and [HandoffState.refusedSpeed] says why.
     */
    suspend fun saveGodotSpeed(clip: Clip, text: String) {
        if (state.running != null) return
        state = state.copy(message = null, refusedSpeed = null)
        val speed = try {
            GodotSpeed.parse(text)
        } catch (e: IllegalArgumentException) {
            state = state.copy(refusedSpeed = RefusedSpeed(clip.id, e.message.orEmpty()))
            return
        }
        working { target.repository.updateClip(target.profileId, clip.id) { it.copy(godotSpeed = speed) } }
        refresh()
    }

    /**
     * Renders [clips] into their handoffs, every clip's unless told otherwise; what is painted stays.
     * A render cannot be cancelled: it runs to the end or to its first failure.
     */
    suspend fun render(clips: List<Clip> = state.clips.map { it.clip }) {
        val notes = mutableListOf<String>()
        run("Rendering…", notes) {
            renderStart = clock.markNow()
            clipRendered(0, clips.size)
            val report = ProfileRenderer(project, target.ffmpeg).render(load(), folder, clips) {
                notes += it.notes
                clipRendered(it.done, it.total)
            }
            (listOf("Rendered ${clipCount(report.files.size)}.") + notes).joinToString("\n")
        }
    }

    /** Shows that [done] of [total] clips are rendered, and the time left once three are. */
    internal fun clipRendered(done: Int, total: Int) {
        state = state.copy(progress = ProgressLine.format("Rendering", done, total, renderStart.elapsedNow()))
    }

    /** Seeds [clip]'s unpainted frames with the settings the profile holds now, and keeps the report. */
    suspend fun seed(clip: Clip) {
        if (state.running != null) return
        state = state.copy(running = "Seeding…", report = null, publishedFolder = null, message = null, seeded = null)
        val report = seeding(clip) {
            val seeder = ClipSeeder(project)
            val profile = load()
            val stored = seeder.clips(profile, folder, clip.id).single()
            seeder.seed(profile, folder, stored).lines.joinToString("\n")
        }
        state = state.copy(running = null)
        if (report != null) state = state.copy(seeded = SeedOutcome(clip.id, report))
        refresh()
    }

    /** Stores [choice] as the way [clip]'s second half is seeded. The ramp pairs stay as they are. */
    suspend fun chooseHalfCycle(clip: Clip, choice: HalfCycleChoice) =
        changeSeed(clip) { it.copy(halfCycle = choice.way) }

    /** Stores whether [clip]'s seed copies painted pixels to the frames whose draft did not change. */
    suspend fun setCarryOver(clip: Clip, carryOver: Boolean) = changeSeed(clip) { it.copy(carryOver = carryOver) }

    /** Adds the ramps [near] and [far] to [clip]'s pairs. */
    suspend fun addPair(clip: Clip, near: String, far: String) = changeSeed(clip) {
        val pair = LimbPair(near, far)
        if (pair in it.pairs) it else it.copy(pairs = it.pairs + pair)
    }

    /** Removes the pair at [index] from [clip]'s pairs. */
    suspend fun removePair(clip: Clip, index: Int) =
        changeSeed(clip) { it.copy(pairs = it.pairs.filterIndexed { i, _ -> i != index }) }

    private suspend fun changeSeed(clip: Clip, change: (SeedSettings) -> SeedSettings) {
        if (state.running != null) return
        state = state.copy(message = null, seeded = null)
        seeding(clip) {
            target.repository.updateClip(target.profileId, clip.id) { it.copy(seed = change(it.seed)) }
        }
        refresh()
    }

    /** Runs [work] off the UI thread; a failure is told beside [clip]. */
    private suspend fun <T : Any> seeding(clip: Clip, work: () -> T): T? =
        offUiThread({ state = state.copy(seeded = SeedOutcome(clip.id, it.orEmpty(), failed = true)) }, work)

    /** Publishes the finished clips and runs the project's `afterPublish`. */
    suspend fun publish() {
        val clips = state.finished
        var written: Path? = null
        val notes = mutableListOf<String>()
        run("Publishing…", notes) {
            val report = publisher.publish(target.profileId, load(), folder, clips) {
                if (it is Publisher.Notice.Unpublished) {
                    notes += "Finished but never published, so not in the engine files: ${it.facings.joinToString()}."
                }
            }
            written = commonFolder(report.files)
            val hook = if (report.hook == null) "" else ", and afterPublish ran"
            (listOf("Published ${fileCount(report.files.size)}$hook.") + notes).joinToString(" ")
        }
        if (written != null) state = state.copy(publishedFolder = written)
    }

    /** Opens the folder the last publish wrote into, in the system's file manager. */
    suspend fun showPublished() {
        val published = state.publishedFolder ?: return
        working { folderOpener.open(published) }
    }

    /** Opens the folder that holds the watched clip's handoff, in the system's file manager. */
    suspend fun showHandoffFolder() {
        val clip = watched ?: return
        working { folderOpener.open(folder.handoffFile(clip).parent) }
    }

    /** Opens [clip]'s handoff for painting, and reads it again once the editor is done with it. */
    suspend fun paint(clip: Clip) {
        state = state.copy(message = null)
        working { editor.open(folder.handoffFile(clip)) }
        refresh()
    }

    /** Opts [clip] in to or out of being published mirrored as well. */
    suspend fun setMirror(clip: Clip, mirror: Boolean) {
        working { target.repository.updateClip(target.profileId, clip.id) { it.copy(mirror = mirror) } }
        refresh()
    }

    /** Runs [work] and shows its report; if it fails, the [notes] it had gathered are the report. */
    private suspend fun run(activity: String, notes: List<String>, work: () -> String) {
        if (state.running != null) return
        state = state.copy(running = activity, report = null, publishedFolder = null, message = null, seeded = null)
        val report = working(work) ?: notes.takeIf { it.isNotEmpty() }?.joinToString("\n")
        state = state.copy(running = null, progress = null, report = report)
        refresh()
    }

    private fun load(): Profile = target.repository.load(target.profileId)

    private suspend fun <T : Any> working(work: () -> T): T? =
        offUiThread({ state = state.copy(message = it) }, work)
}

/** The deepest folder that holds every one of [files], or null when there are none. */
private fun commonFolder(files: List<Path>): Path? =
    files.map { it.parent }.reduceOrNull { common, next ->
        var shared = common
        while (shared != null && !next.startsWith(shared)) shared = shared.parent
        shared
    }
