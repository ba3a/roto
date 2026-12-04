package com.roto.core.export

import com.roto.core.image.Raster

private const val MAX_SHEET_SIDE = 16_384
private const val INDEX_DIGITS = 3

/**
 * One animation of a sheet.
 *
 * @property stem what its frames' file names start with
 * @property tag the name of its frame tag
 * @property frames its frames
 */
class SheetAnimation(val stem: String, val tag: String, val frames: ExportFrames)

/**
 * One frame as a sheet holds it.
 *
 * @property filename `<stem>_<index>.png`, the index within its animation padded to three digits
 * @property x the left edge of its cell in the sheet
 * @property y the top edge of its cell in the sheet
 * @property width the width of its cell
 * @property height the height of its cell
 * @property durationMs how long the frame shows, in milliseconds
 */
data class SheetFrame(
    val filename: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val durationMs: Int,
)

/**
 * The run of a sheet's frames that is one animation.
 *
 * @property name the animation's tag name
 * @property from the index of its first frame among the sheet's frames
 * @property to the index of its last frame, inclusive
 */
data class SheetTag(val name: String, val from: Int, val to: Int)

/**
 * A packed sheet.
 *
 * @property image the sheet's pixels; a cell no frame fills is transparent
 * @property frames the frames in play order, animation after animation
 * @property tags one tag per animation, in the same order
 */
class PackedSheet(val image: Raster, val frames: List<SheetFrame>, val tags: List<SheetTag>)

/**
 * Lays the frames of animations out on one sheet, row by row, each in a cell of its own size: nothing is
 * trimmed, rotated, padded or extruded, so the ground line and root stay where they were drawn.
 */
object SheetPacker {

    /**
     * The sheet of [animations], as many cells wide as fit in [maxWidth] pixels, but at least one and no
     * more than there are frames. All frames are of one size and no two animations share a stem. A sheet
     * over 16384 px on either side is refused with an [IllegalArgumentException] naming its size.
     */
    fun pack(animations: List<SheetAnimation>, maxWidth: Int): PackedSheet {
        require(animations.isNotEmpty()) { "A sheet needs at least one animation" }
        require(maxWidth >= 1) { "A sheet's maximum width is at least 1 px, got $maxWidth" }
        val repeated = animations.groupBy { it.stem }.entries.firstOrNull { it.value.size > 1 }
        require(repeated == null) { "Two animations of a sheet have the file name stem '${repeated?.key}'" }
        val images = animations.flatMap { animation -> animation.frames.frames.map { it.image } }
        val cellWidth = images.first().width
        val cellHeight = images.first().height
        images.forEach { image ->
            require(image.width == cellWidth && image.height == cellHeight) {
                "The frames of a sheet differ in size: ${cellWidth}x$cellHeight and ${image.width}x${image.height}"
            }
        }
        val columns = maxOf(1, minOf(images.size, maxWidth / cellWidth))
        val rows = (images.size + columns - 1) / columns
        val width = columns.toLong() * cellWidth
        val height = rows.toLong() * cellHeight
        require(width <= MAX_SHEET_SIDE && height <= MAX_SHEET_SIDE) {
            "The sheet would be ${width}x$height px; a side is at most $MAX_SHEET_SIDE px"
        }

        val image = Raster(width.toInt(), height.toInt())
        val frames = mutableListOf<SheetFrame>()
        val tags = mutableListOf<SheetTag>()
        animations.forEach { animation ->
            val from = frames.size
            animation.frames.frames.forEachIndexed { index, frame ->
                val x = frames.size % columns * cellWidth
                val y = frames.size / columns * cellHeight
                place(frame.image, image, x, y)
                val filename = "${animation.stem}_${index.toString().padStart(INDEX_DIGITS, '0')}.png"
                frames += SheetFrame(filename, x, y, cellWidth, cellHeight, frame.durationMs)
            }
            tags += SheetTag(animation.tag, from, frames.lastIndex)
        }
        return PackedSheet(image, frames, tags)
    }

    private fun place(cell: Raster, sheet: Raster, left: Int, top: Int) {
        for (y in 0 until cell.height) {
            for (x in 0 until cell.width) {
                sheet[left + x, top + y] = cell[x, y]
            }
        }
    }
}
