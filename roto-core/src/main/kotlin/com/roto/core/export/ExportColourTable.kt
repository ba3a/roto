package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.Raster
import com.roto.core.palette.Palette

private const val MAX_ENTRIES = 256

/**
 * The colour table of an indexed export: a transparent entry 0 when [transparent], then the project
 * [palette], then the colours the frames hold beyond it in order of first appearance. Nothing is
 * quantised. [colourOf] gives the colour a pixel is stored as, or null for a transparent pixel. More
 * than 256 entries is refused with an [IllegalArgumentException] naming [name] and [format].
 */
internal class ExportColourTable(
    palette: Palette,
    transparent: Boolean,
    private val name: String,
    private val format: String,
    private val colourOf: (Int) -> Int?,
) {
    /** The entry of transparent pixels, or null when the table has none. */
    val transparentIndex: Int? = if (transparent) 0 else null

    /** The colours in table order. */
    val entries = mutableListOf<Int>()

    private val byColour = HashMap<Int, Int>()

    /** The bits of an index into the table once padded to a power of two, at least 1. */
    val bits: Int
        get() = maxOf(1, Int.SIZE_BITS - (entries.size - 1).countLeadingZeroBits())

    init {
        if (transparent) entries += Argb.TRANSPARENT
        palette.colors.forEach { colour ->
            byColour.putIfAbsent(colour, entries.size)
            entries += colour
        }
    }

    /** The row-major table indices of [image]'s pixels. */
    fun indices(image: Raster): ByteArray {
        val pixels = image.toArgbArray()
        return ByteArray(pixels.size) { indexOf(pixels[it]).toByte() }
    }

    private fun indexOf(pixel: Int): Int {
        val colour = colourOf(pixel)
            ?: return checkNotNull(transparentIndex) { "A frame with a background holds a transparent pixel" }
        return byColour.getOrPut(colour) {
            require(entries.size < MAX_ENTRIES) {
                "$name needs more than $MAX_ENTRIES colours for $format: the palette and the colours it lacks"
            }
            entries += colour
            entries.lastIndex
        }
    }
}
