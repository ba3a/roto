package com.roto.core.image

/** Integer nearest-neighbour enlargement of a [Raster]: every output pixel is one the input holds. */
object NearestScale {

    /** The smallest factor [scale] takes. */
    const val MIN_FACTOR: Int = 1

    /** The largest factor [scale] takes. */
    const val MAX_FACTOR: Int = 16

    /** The longest side, in pixels, a scaled raster may have. */
    const val MAX_SIDE: Int = 4096

    /**
     * A new raster in which each pixel of [raster] is a [factor] by [factor] block; [raster] is not changed.
     * A factor outside [MIN_FACTOR]..[MAX_FACTOR], or a result over [MAX_SIDE] on either side, fails with an
     * [IllegalArgumentException].
     */
    fun scale(raster: Raster, factor: Int): Raster {
        require(factor in MIN_FACTOR..MAX_FACTOR) { "Scale must be $MIN_FACTOR to $MAX_FACTOR, got $factor" }
        val width = raster.width * factor
        val height = raster.height * factor
        require(width <= MAX_SIDE && height <= MAX_SIDE) {
            "A scaled size of ${width}x$height exceeds the limit of $MAX_SIDE px per side"
        }
        return Raster.of(width, height) { x, y -> raster[x / factor, y / factor] }
    }
}
