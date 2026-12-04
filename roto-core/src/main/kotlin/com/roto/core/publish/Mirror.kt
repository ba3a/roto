package com.roto.core.publish

import com.roto.core.image.Raster
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.project.ProjectConfig

/**
 * Mirrors a published frame left to right across the whole canvas. The canvas is centred on the
 * figure's root, so the mirrored figure stands where the original did, on the same ground row.
 */
object Mirror {

    /** The facing [clip] may be mirrored into: the one `roto.json` pairs it with, unless [profile] films that itself. */
    fun target(config: ProjectConfig, profile: Profile, clip: Clip): String? =
        config.mirrorFacing(clip.facing)?.takeIf { profile.clip(clip.action, it) == null }

    /** [raster] mirrored left to right. */
    fun flip(raster: Raster): Raster =
        Raster.of(raster.width, raster.height) { x, y -> raster[raster.width - 1 - x, y] }
}
