package com.roto.core.export

import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.project.Project
import com.roto.core.publish.ArtProgress
import com.roto.core.publish.BaseProfile
import com.roto.core.publish.ClipManifestCodec
import com.roto.core.publish.ManifestFrame
import com.roto.core.publish.Mirror
import com.roto.core.template.PathTemplate
import com.roto.core.template.RelativePath
import com.roto.core.template.TemplateVariable
import com.roto.core.template.TemplateValues
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * One facing of an action, as a profile publishes it.
 *
 * @property profile the id of the profile it is published under
 * @property action the action
 * @property facing the facing
 */
data class PublishedFacing(val profile: String, val action: String, val facing: String) {
    /** `<profile>/<action>_<facing>`. */
    override fun toString(): String = "$profile/${action}_$facing"
}

/**
 * One animation of an engine file, as its manifest in the consuming project describes it.
 *
 * @property name its name in the file: `<action>_<facing>`, after `<profile>_` in a file that spans profiles
 * @property of the facing it is
 * @property loop whether it repeats
 * @property frames its published frames in play order
 * @property chosenSpeed the artist's [godotSpeed][Clip.godotSpeed] of the filmed clip it is published from
 */
class PublishedAnimation(
    val name: String,
    val of: PublishedFacing,
    val loop: Boolean,
    val frames: List<ManifestFrame>,
    val chosenSpeed: Int? = null,
) {
    /** Where its published frames are in [project]. */
    fun files(project: Project): List<Path> =
        frames.map { RelativePath.resolve(project.root, it.file, "frame file") }

    /** Its frames read from [project]; one that cannot be read or is not canvas size is an [IOException]. */
    fun read(project: Project): ExportFrames {
        val images = files(project).map { readFrame(project, it) }
        return ExportFrames(name, loop, images.zip(frames) { image, frame -> ExportFrame(image, frame.durationMs) })
    }

    private fun readFrame(project: Project, file: Path): Raster {
        val image = decode(file)
        val canvas = project.config.canvas
        if (image.width != canvas.width || image.height != canvas.height) {
            throw IOException(
                "the published frame $file is ${image.width}x${image.height}, " +
                    "not the canvas ${canvas.width}x${canvas.height}",
            )
        }
        return image
    }

    private fun decode(file: Path): Raster = try {
        PngCodec.read(file)
    } catch (e: IOException) {
        throw unreadable(file, e)
    } catch (e: IllegalArgumentException) {
        throw unreadable(file, e)
    }

    private fun unreadable(file: Path, cause: Exception) =
        IOException("the published frame $file cannot be read: ${cause.message}", cause)
}

/**
 * The animations that share one expansion of a format's path, and so one set of files.
 *
 * @property member one facing whose path expands to this group's, which names its files
 * @property animations the published animations in order: profile id, then `roto.json` action and facing order
 */
class AnimationGroup(val member: PublishedFacing, val animations: List<PublishedAnimation>)

/**
 * What a format's path holds after a publish.
 *
 * @property groups the groups the publish touched
 * @property unpublished the finished facings those groups lack, as they were never published
 * @property manifests the manifest path of every facing of the profiles looked at, published or not
 */
class CollectedAnimations(
    val groups: List<AnimationGroup>,
    val unpublished: List<PublishedFacing>,
    val manifests: List<Path>,
)

/**
 * Groups what is published in a consuming project by a format's path, and collects each group's
 * animations from the published manifests, so a publish of a few clips never drops the others.
 *
 * @property project the consuming project
 * @property repository the project's profiles, of which those that share a path are read
 * @property profileId the profile being published
 * @property source the profile and folder whose clips [profileId] publishes: its own, or a variant's base's
 */
class PublishedAnimations(
    private val project: Project,
    private val repository: ProfileRepository,
    private val profileId: String,
    private val source: BaseProfile,
) {

    /** A facing a profile may have published: the filmed [clip], whose handoff is in [folder], or its mirror. */
    private class Candidate(val of: PublishedFacing, val clip: Clip, val folder: ProfileFolder)

    /**
     * The groups of [path] that hold any of [published]. The candidates of a group are the current clips
     * of every profile that shares it and the mirrored facings they opt in to; those with a published
     * manifest are its animations. A profile that shares a group and cannot be loaded is an [IOException].
     */
    fun collect(path: PathTemplate, published: List<PublishedFacing>): CollectedAnimations {
        val touched = published.map { expand(path, it) }.distinct()
        val candidates = (repository.ids() + profileId).distinct().sorted()
            .filter { id -> id == profileId || mayShare(path, id, touched) }
            .flatMap(::candidates)
        val spans = TemplateVariable.PROFILE !in path.variables
        val unpublished = mutableListOf<PublishedFacing>()
        val groups = touched.mapNotNull { text ->
            val animations = candidates.filter { expand(path, it.of) == text }.mapNotNull { candidate ->
                animation(candidate, spans).also {
                    if (it == null && isFinished(candidate)) unpublished += candidate.of
                }
            }
            animations.firstOrNull()?.let { AnimationGroup(it.of, animations) }
        }
        return CollectedAnimations(groups, unpublished, candidates.map { manifestFile(it.of) })
    }

    private fun expand(path: PathTemplate, of: PublishedFacing): String =
        path.expand(TemplateValues(of.profile, of.action, of.facing))

    /** Whether any facing profile [id] could publish expands [path] to one of [touched], without loading it. */
    private fun mayShare(path: PathTemplate, id: String, touched: List<String>): Boolean =
        project.config.actions.any { action ->
            project.config.facings.any { facing -> expand(path, PublishedFacing(id, action, facing)) in touched }
        }

    /** What profile [id] may have published, in `roto.json` action and facing order. */
    private fun candidates(id: String): List<Candidate> {
        val owner = if (id == profileId) source else load(id)
        val config = project.config
        return owner.profile.clips
            .filter { it.action in config.actions && it.facing in config.facings }
            .flatMap { clip ->
                val mirror = Mirror.target(config, owner.profile, clip)?.takeIf { clip.mirror }
                listOfNotNull(clip.facing, mirror).map { facing ->
                    Candidate(PublishedFacing(id, clip.action, facing), clip, owner.folder)
                }
            }
            .sortedWith(
                compareBy<Candidate> { config.actions.indexOf(it.of.action) }
                    .thenBy { config.facings.indexOf(it.of.facing) },
            )
    }

    /** The profile whose clips profile [id] publishes. */
    private fun load(id: String): BaseProfile = try {
        val profile: Profile = repository.load(id)
        val variant = profile.variant
        if (variant == null) {
            BaseProfile(profile, repository.folder(id))
        } else {
            BaseProfile(repository.load(variant.base), repository.folder(variant.base))
        }
    } catch (e: IOException) {
        throw IOException("profile '$id' cannot be loaded: ${e.message}", e)
    }

    /** The published animation of [candidate], or null when it has no manifest. */
    private fun animation(candidate: Candidate, spans: Boolean): PublishedAnimation? {
        val of = candidate.of
        val file = manifestFile(of)
        if (!Files.exists(file)) return null
        val manifest = ClipManifestCodec.read(file)
        val prefix = if (spans) "${of.profile}_" else ""
        val name = "$prefix${of.action}_${of.facing}"
        return PublishedAnimation(name, of, manifest.loop, manifest.frames, candidate.clip.godotSpeed)
    }

    private fun manifestFile(of: PublishedFacing): Path = project.manifestFile(of.profile, of.action, of.facing)

    private fun isFinished(candidate: Candidate): Boolean =
        ArtProgress.of(candidate.folder.handoffFile(candidate.clip), candidate.clip.id).finished
}
