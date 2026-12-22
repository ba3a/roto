package com.roto.core.seed

import com.roto.core.palette.ProjectPalette
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.project.Project
import java.io.IOException
import java.nio.file.Files

private const val RENDER_FIRST = "Render the clip first"

/**
 * Seeds the handoffs of a profile's clips through [SeedWriter], with the ramps of [project] and each
 * clip's own loop flag and seed settings: what both front ends call. A variant has no handoffs and is
 * refused. Every failure is a [SeedException] that names the clip.
 */
class ClipSeeder(private val project: Project) {

    /** The clips to seed: the one called [name], or every clip of [profile] that has a handoff. */
    fun clips(profile: Profile, folder: ProfileFolder, name: String? = null): List<Clip> {
        refuseVariant(profile)
        if (name == null) {
            return profile.clips.filter { Files.exists(folder.handoffFile(it)) }
                .ifEmpty { throw SeedException(RENDER_FIRST) }
        }
        val clip = profile.clips.firstOrNull { it.id == name }
            ?: throw SeedException("The profile has no clip '$name'")
        requireHandoff(folder, clip)
        return listOf(clip)
    }

    /** Seeds [clip] of [profile], stored in [folder]. */
    fun seed(profile: Profile, folder: ProfileFolder, clip: Clip): SeedReport {
        refuseVariant(profile)
        requireHandoff(folder, clip)
        return try {
            SeedWriter.write(folder.handoffFile(clip), clip, { ProjectPalette.load(project).ramps })
        } catch (e: IOException) {
            throw SeedException("${clip.id}: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw SeedException("${clip.id}: ${e.message}", e)
        }
    }

    private fun refuseVariant(profile: Profile) {
        if (profile.variant != null) throw SeedException("The profile is a variant: a variant has no handoffs")
    }

    private fun requireHandoff(folder: ProfileFolder, clip: Clip) {
        if (!Files.exists(folder.handoffFile(clip))) throw SeedException("${clip.id}: $RENDER_FIRST")
    }
}
