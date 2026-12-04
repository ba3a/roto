package com.roto.core.palette

import com.roto.core.project.Project

/**
 * Appends a colour to a project's palette file, after the colours already there. Only a `.hex` palette
 * with room for one more colour, and without that colour, can take it; [unavailableReason] says which
 * of these fails, in words fit to show the artist. A palette file that cannot be read or written is an
 * [java.io.IOException].
 */
object PaletteAddition {

    /** Why [colour] cannot be added to [project]'s palette file, or null when it can. */
    fun unavailableReason(project: Project, colour: Int): String? =
        reason(project, PaletteCodec.read(project.paletteFile), colour)

    /**
     * Writes [project]'s palette file with the opaque [colour] appended, and returns the new palette.
     * When [unavailableReason] gives a reason, nothing is written and an [IllegalArgumentException]
     * carries it.
     */
    fun add(project: Project, colour: Int): Palette {
        val palette = PaletteCodec.read(project.paletteFile)
        reason(project, palette, colour)?.let { throw IllegalArgumentException(it) }
        val added = Palette(palette.colors + colour)
        PaletteCodec.write(added, project.paletteFile)
        return added
    }

    private fun reason(project: Project, palette: Palette, colour: Int): String? = when {
        !PaletteCodec.canWrite(project.paletteFile) ->
            "${project.config.palette} is not a .hex file, and Roto writes only .hex palettes"
        colour in palette -> "${HexColor.format(colour)} is already in the palette"
        palette.colors.size >= Palette.MAX_COLORS -> "The palette is full: it holds ${Palette.MAX_COLORS} colours"
        else -> null
    }
}
