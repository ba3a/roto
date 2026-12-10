package com.roto.core.export

import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.publish.BaseProfile
import java.nio.file.Path

/** What an [AnimationExporter] exports: a [ClipExport] or a [ModelExport]. */
sealed interface ExportSource {
    /** The folder of the profile whose exports folder takes the file. */
    val folder: ProfileFolder
}

/**
 * A clip of a profile, exported as the flipbook shows it.
 *
 * @property profileId the id of the profile exported
 * @property profile the profile exported
 * @property folder its folder, whose exports folder takes the file
 * @property clip the clip; for a variant, one of its base's
 * @property mirrored whether the clip is exported flipped, as the facing `roto.json` pairs it with
 * @property base the profile a variant recolours; ignored unless [profile] is a variant
 */
class ClipExport(
    val profileId: String,
    val profile: Profile,
    override val folder: ProfileFolder,
    val clip: Clip,
    val mirrored: Boolean = false,
    val base: BaseProfile? = null,
) : ExportSource {
    /** This source seen flipped. */
    internal fun mirrored(): ClipExport = ClipExport(profileId, profile, folder, clip, mirrored = true, base)
}

/**
 * A model of a profile, exported frame for frame as it is stored: at canvas size, with its own durations
 * and loop flag. Its file name ends in `_model`, so it never replaces the export of a clip.
 *
 * @property folder the folder of the profile that holds the model
 * @property key the model's `<action>_<facing>`
 */
class ModelExport(override val folder: ProfileFolder, val key: String) : ExportSource

/**
 * What an export holds, known before anything is written.
 *
 * @property frames the frames as the encoder takes them, named `<action>_<facing>`
 * @property painted how many of the frames show the artist's art
 */
class ExportContent(val frames: ExportFrames, val painted: Int) {
    /** How many frames are exported. */
    val total: Int get() = frames.frames.size

    /** Whether any exported frame shows something other than art, so the file is marked as a draft. */
    val isDraft: Boolean get() = painted < total
}

/**
 * A background colour outside the project palette, and the palette colour used for it.
 *
 * @property requested the colour asked for
 * @property used the nearest palette colour in OKLab
 */
data class BackgroundMapping(val requested: Int, val used: Int)

/**
 * What an export wrote.
 *
 * @property file the file written
 * @property painted how many of its frames show the artist's art
 * @property total how many frames it has
 * @property mappedBackground how the background was mapped onto the palette, or null when it was not
 */
class ExportResult(val file: Path, val painted: Int, val total: Int, val mappedBackground: BackgroundMapping?)
