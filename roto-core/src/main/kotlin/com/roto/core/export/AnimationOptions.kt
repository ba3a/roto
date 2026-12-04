package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.NearestScale

/** The scale of an animated export until another is chosen. */
const val DEFAULT_EXPORT_SCALE: Int = 4

/**
 * The choices of one animated export. Whether it loops is not among them: that is the clip's own.
 *
 * @property format the file format
 * @property scale the nearest-neighbour factor, [NearestScale.MIN_FACTOR] to [NearestScale.MAX_FACTOR]
 * @property background the opaque [Argb] colour behind the figure, or `null` to keep transparency
 */
data class AnimationOptions(
    val format: AnimationFormat = AnimationFormat.GIF,
    val scale: Int = DEFAULT_EXPORT_SCALE,
    val background: Int? = null,
) {
    init {
        require(scale in NearestScale.MIN_FACTOR..NearestScale.MAX_FACTOR) {
            "Scale must be ${NearestScale.MIN_FACTOR} to ${NearestScale.MAX_FACTOR}, got $scale"
        }
        require(background == null || Argb.alpha(background) == Argb.OPAQUE_ALPHA) {
            "A background must be opaque, got ${background?.let(Argb::format)}"
        }
    }
}
