package com.roto.core.export

import com.roto.core.image.PngCodec
import com.roto.core.project.OutputFormat
import com.roto.core.project.Project
import java.nio.file.Path

/**
 * Writes a group of published animations as one sprite sheet and its Aseprite-style JSON.
 *
 * @property project the consuming project whose published frames the sheet is packed from
 * @property format the `formats` entry that asks for it
 */
class SheetWriter(private val project: Project, private val format: OutputFormat.Sheet) : FormatWriter {

    override val extensions: List<String> = listOf("png", "json")

    override fun write(group: AnimationGroup, files: List<Path>) {
        val (image, json) = files
        val sheet = SheetPacker.pack(
            group.animations.map { SheetAnimation(it.name, it.name, it.read(project)) },
            format.maxWidth,
        )
        PngCodec.write(sheet.image, image)
        SheetJsonCodec.write(SheetJson.of(sheet, image.fileName.toString(), format.layout), json)
    }
}
