package com.roto.core.export

import com.roto.core.io.AtomicFile
import com.roto.core.project.OutputFormat
import java.nio.file.Path

/**
 * Writes a group of published animations as one Godot `SpriteFrames` resource that references their
 * published frames.
 *
 * @property format the `formats` entry that asks for it
 */
class GodotWriter(private val format: OutputFormat.GodotFrames) : FormatWriter {

    override val extensions: List<String> = listOf("tres")

    override fun write(group: AnimationGroup, files: List<Path>) {
        val animations = group.animations.map { GodotAnimation(it.name, it.loop, it.frames, it.chosenSpeed) }
        val text = GodotFramesWriter.write(animations, format.resRoot)
        AtomicFile.write(files.single()) { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
