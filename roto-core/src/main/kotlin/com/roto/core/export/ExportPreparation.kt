package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.NearestScale
import com.roto.core.image.Raster

/** What every [AnimationEncoder] does to its frames before writing them: background, then scale. */
object ExportPreparation {

    private const val OPAQUE_FROM = 128

    /**
     * [frames] as new rasters. With a background in [options], a pixel with alpha under 128 becomes that
     * colour and every other pixel becomes opaque; without one, pixels are unchanged. Each frame is then
     * enlarged through [NearestScale], which refuses a result that is too large. [frames] is not changed.
     */
    fun prepare(frames: ExportFrames, options: AnimationOptions): ExportFrames {
        val prepared = frames.frames.map { frame ->
            val filled = options.background?.let { fill(frame.image, it) } ?: frame.image
            ExportFrame(NearestScale.scale(filled, options.scale), frame.durationMs)
        }
        return ExportFrames(frames.name, frames.loop, prepared)
    }

    private fun fill(image: Raster, background: Int): Raster = Raster.of(image.width, image.height) { x, y ->
        val pixel = image[x, y]
        if (Argb.alpha(pixel) < OPAQUE_FROM) {
            background
        } else {
            Argb.of(Argb.red(pixel), Argb.green(pixel), Argb.blue(pixel))
        }
    }
}
