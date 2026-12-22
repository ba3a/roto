package com.roto.core.publish

import com.roto.core.ase.AseCodec
import com.roto.core.export.EngineFiles
import com.roto.core.export.PublishedAnimations
import com.roto.core.export.PublishedFacing
import com.roto.core.image.PngCodec
import com.roto.core.process.ProcessResult
import com.roto.core.process.ProcessRunner
import com.roto.core.process.SystemProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.project.Project
import com.roto.core.template.RelativePath
import com.roto.core.variant.RampSwap
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Publishes a profile's finished clips into the consuming [project]:
 *
 * 1. each clip's [art][ArtFrames] is read from its handoff, [retimed][PublishedFrames] and written frame by frame where the
 *    project's `output` template says, with a [ClipManifest] where its `manifest` template says;
 *    frame files a longer earlier publish left beyond the new last frame are removed;
 * 2. a clip that opted in to mirroring is also published, [flipped][Mirror], as the facing its
 *    mirror pair names — never over a facing the profile has filmed itself;
 * 3. the [engine files][EngineFiles] the project's `formats` ask for are rebuilt from what is published,
 *    reading the other profiles that share them from [repository];
 * 4. the project's `afterPublish` command runs last, in the project root.
 *
 * A [variant][Profile.variant] has no clips: it publishes the finished clips of its [BaseProfile], each
 * [retimed][PublishedFrames], [recoloured][RampSwap] and then mirrored as the base's opt-in says, under
 * the variant's own profile id. Unfinished base clips are skipped and named in the [Report].
 *
 * Every rule about names, sizes and places comes from `roto.json`; Roto knows nothing of what the
 * consuming project does with the files.
 */
class Publisher(
    private val project: Project,
    private val repository: ProfileRepository,
    private val runner: ProcessRunner = SystemProcessRunner,
) {

    /**
     * What a publish did: every [files] it wrote, and the `afterPublish` [hook]'s result, if one ran.
     *
     * @property files every frame and manifest written, in clip order, then every engine file
     * @property hook the `afterPublish` command's result, or null when none is configured
     * @property skipped the ids of the base clips a variant skipped because they are not finished; empty otherwise
     * @property unpublished the finished facings, as `<profile>/<action>_<facing>`, that the engine files
     *   written lack because they were never published
     */
    class Report(
        val files: List<Path>,
        val hook: ProcessResult?,
        val skipped: List<String> = emptyList(),
        val unpublished: List<String> = emptyList(),
    )

    /**
     * A warning of a publish, told as soon as it is known: a publish that fails later returns no [Report].
     */
    sealed interface Notice {
        /**
         * A variant skips these base clips because they are not finished.
         *
         * @property clips the ids of the skipped clips
         */
        data class Skipped(val clips: List<String>) : Notice

        /**
         * The engine files lack these finished facings because they were never published.
         *
         * @property facings the facings, as `<profile>/<action>_<facing>`
         */
        data class Unpublished(val facings: List<String>) : Notice
    }

    /** One facing as this publish wrote it: its frames and manifest. */
    private class Written(val of: PublishedFacing, val files: List<Path>)

    /**
     * Publishes [clips] — all of [profile]'s unless told otherwise — of the profile [profileId] stored in
     * [folder]. When [profile] is a variant, [base] is the profile it recolours and [clips] are ignored:
     * every finished clip of [base] is published. [onNotice] is told of each warning.
     */
    fun publish(
        profileId: String,
        profile: Profile,
        folder: ProfileFolder,
        clips: List<Clip> = profile.clips,
        base: BaseProfile? = null,
        onNotice: (Notice) -> Unit = {},
    ): Report {
        val variant = profile.variant
        val written: List<Written>
        var skipped = emptyList<String>()
        try {
            if (variant == null) {
                require(clips.isNotEmpty()) { "There is nothing to publish" }
                checkMirrors(profile, clips)
                written = clips.flatMap { publishClip(profileId, it, folder) { frames -> frames } }
            } else {
                requireNotNull(base) { "Variant of '${variant.base}' needs its base profile to publish" }
                val (finished, unfinished) = base.profile.clips.partition {
                    ArtProgress.of(base.folder.handoffFile(it), it.id).finished
                }
                require(finished.isNotEmpty()) { "Nothing to publish: no finished clip in the base profile" }
                skipped = unfinished.map { it.id }
                if (skipped.isNotEmpty()) onNotice(Notice.Skipped(skipped))
                checkMirrors(base.profile, finished)
                val recolour = PublishedFrames.recolouring(project, variant)
                written = finished.flatMap { clip -> publishClip(profileId, clip, base.folder, recolour) }
            }
        } catch (e: IllegalArgumentException) {
            throw PublishException(e.message ?: "Publish failed", e)
        }
        val files = written.flatMap { it.files }
        val source = if (variant == null) BaseProfile(profile, folder) else checkNotNull(base)
        val engine = writeEngineFiles(profileId, source, written.map { it.of }, files)
        val unpublished = engine.unpublished.map { it.toString() }
        if (unpublished.isNotEmpty()) onNotice(Notice.Unpublished(unpublished))
        return Report(files + engine.files, runHook(profileId), skipped, unpublished)
    }

    /**
     * Writes [clip], whose handoff is in [folder], under [profileId]; [recolour] changes
     * its retimed frames before they are mirrored.
     */
    private fun publishClip(
        profileId: String,
        clip: Clip,
        folder: ProfileFolder,
        recolour: (List<ArtFrame>) -> List<ArtFrame>,
    ): List<Written> {
        val handoff = folder.handoffFile(clip)
        require(Files.exists(handoff)) { "${clip.id} has no handoff yet; render it first" }
        val frames = recolour(PublishedFrames.of(clip, AseCodec.read(handoff)))
        val published = write(profileId, clip, clip.facing, frames, mirrored = false)
        val mirror = if (clip.mirror) {
            val facing = checkNotNull(project.config.mirrorFacing(clip.facing))
            listOf(write(profileId, clip, facing, PublishedFrames.mirrored(frames), mirrored = true))
        } else {
            emptyList()
        }
        return listOf(published) + mirror
    }

    private fun write(
        profileId: String,
        clip: Clip,
        facing: String,
        frames: List<ArtFrame>,
        mirrored: Boolean,
    ): Written {
        val files = frames.mapIndexed { index, frame ->
            project.frameFile(profileId, clip.action, facing, index).also { PngCodec.write(frame.image, it) }
        }
        removeStaleFrames(profileId, clip.action, facing, from = frames.size)
        val manifestFile = project.manifestFile(profileId, clip.action, facing)
        val manifest = ClipManifest(
            action = clip.action,
            facing = facing,
            source = clip.id,
            mirrored = mirrored,
            loop = clip.loop,
            frames = files.zip(frames) { file, frame -> ManifestFrame(rootRelative(file), frame.durationMs) },
        )
        ClipManifestCodec.write(manifest, manifestFile)
        return Written(PublishedFacing(profileId, clip.action, facing), files + listOf(manifestFile))
    }

    /** Deletes the frame files a longer earlier publish of this clip left past its new last frame. */
    private fun removeStaleFrames(profileId: String, action: String, facing: String, from: Int) {
        generateSequence(from) { it + 1 }
            .map { project.frameFile(profileId, action, facing, it) }
            .takeWhile { Files.isRegularFile(it) }
            .forEach { Files.delete(it) }
    }

    private fun checkMirrors(profile: Profile, clips: List<Clip>) {
        for (clip in clips.filter { it.mirror }) {
            val facing = requireNotNull(project.config.mirrorFacing(clip.facing)) {
                "${clip.id} asks to be mirrored, but roto.json pairs ${clip.facing} with no facing"
            }
            require(Mirror.target(project.config, profile, clip) != null) {
                "${clip.id} asks to be mirrored into ${clip.action}_$facing, which is filmed itself; " +
                    "turn mirroring off for one of them"
            }
        }
    }

    private fun writeEngineFiles(
        profileId: String,
        source: BaseProfile,
        published: List<PublishedFacing>,
        files: List<Path>,
    ): EngineFiles.Result = try {
        EngineFiles(project, PublishedAnimations(project, repository, profileId, source)).write(published, files)
    } catch (e: IOException) {
        throw engineFailure(e)
    } catch (e: IllegalArgumentException) {
        throw engineFailure(e)
    }

    private fun engineFailure(cause: Exception) = PublishException(
        "The frames are published, but the files roto.json lists in formats failed: ${cause.message}",
        cause,
    )

    private fun runHook(profileId: String): ProcessResult? {
        val command = project.afterPublishCommand(profileId)
        if (command.isEmpty()) return null
        val resolved = listOf(program(command.first())) + command.drop(1)
        val result = try {
            runner.run(resolved, project.root)
        } catch (e: IOException) {
            throw PublishException("The frames are published, but afterPublish could not start: ${e.message}", e)
        }
        if (result.exitCode != 0) {
            val reason = result.stderr.lines().filter { it.isNotBlank() }.takeLast(ERROR_LINES).joinToString("\n")
            throw PublishException(
                "The frames are published, but afterPublish failed with exit code ${result.exitCode}: $reason",
            )
        }
        return result
    }

    /**
     * The program to start: a path like `./gradlew.bat` or `tools/sync` is resolved inside the project
     * root, since Windows would look for it beside Roto instead; a bare name is left for `PATH`.
     */
    private fun program(name: String): String =
        if ('/' in name) {
            RelativePath.resolve(project.root, name.removePrefix("./"), "afterPublish program").toString()
        } else {
            name
        }

    private fun rootRelative(file: Path): String = project.root.relativize(file).joinToString("/")

    private companion object {
        const val ERROR_LINES = 5
    }
}
