package com.roto.core.export

import com.roto.core.image.Raster

/**
 * One frame of an export.
 *
 * @property image the frame's pixels
 * @property durationMs how long the frame shows, in milliseconds, at least 1
 */
class ExportFrame(val image: Raster, val durationMs: Int) {
    init {
        require(durationMs >= 1) { "A frame lasts at least 1 ms, got $durationMs" }
    }
}

/**
 * An animation as an encoder takes it.
 *
 * @property name what is exported, for file names and messages
 * @property loop whether the animation repeats forever; otherwise it plays once
 * @property frames the frames in play order: at least one, all of one size
 */
class ExportFrames(val name: String, val loop: Boolean, val frames: List<ExportFrame>) {
    init {
        require(frames.isNotEmpty()) { "$name has no frames to export" }
        val first = frames.first().image
        frames.forEach { frame ->
            require(frame.image.width == first.width && frame.image.height == first.height) {
                "The frames of $name differ in size: ${first.width}x${first.height} and " +
                    "${frame.image.width}x${frame.image.height}"
            }
        }
    }
}
