package com.roto.core.export

import com.roto.core.publish.ManifestFrame
import com.roto.core.template.RelativePath
import com.roto.core.template.SafeName
import java.math.BigDecimal

/** A speed times a duration in milliseconds is a number of frame units, scaled by ten to this power. */
private const val MS_SCALE = 3

/**
 * One animation of a Godot `SpriteFrames` resource.
 *
 * @property name what Godot calls it
 * @property loop whether it repeats
 * @property frames its published frames in play order, at least one
 * @property chosenSpeed the artist's speed for it, used only while its own is not whole; see [GodotSpeed]
 */
class GodotAnimation(
    val name: String,
    val loop: Boolean,
    val frames: List<ManifestFrame>,
    val chosenSpeed: Int? = null,
) {
    init {
        SafeName.validate(name, "animation name")
        require(frames.isNotEmpty()) { "The animation $name has no frames" }
    }
}

/**
 * Writes the text of a Godot 4 `SpriteFrames` resource (`.tres`) that shows published frame PNGs. It
 * carries no `uid`: Godot adds one on import. Lines end in `\n`, and numbers never pass through a locale.
 */
object GodotFramesWriter {

    /**
     * The resource holding [animations] in the order given. Each distinct frame file is one texture,
     * numbered by first use. [resRoot] is the folder of the Godot project relative to the consuming
     * project's root, where `res://` starts, or empty when they are the same folder; a frame outside it
     * is refused with an [IllegalArgumentException].
     */
    fun write(animations: List<GodotAnimation>, resRoot: String): String {
        if (resRoot.isNotEmpty()) RelativePath.validate(resRoot, "resRoot")
        require(animations.isNotEmpty()) { "A SpriteFrames resource needs at least one animation" }
        val repeated = animations.groupBy { it.name }.entries.firstOrNull { it.value.size > 1 }
        require(repeated == null) { "Two animations are named '${repeated?.key}'" }
        val ids = animations.flatMap { animation -> animation.frames.map { it.file } }
            .distinct()
            .withIndex()
            .associate { (index, file) -> file to "${index + 1}_0" }
        val resources = ids.entries.joinToString("") { (file, id) ->
            "[ext_resource type=\"Texture2D\" path=\"${resPath(file, resRoot)}\" id=\"$id\"]\n"
        }
        val blocks = animations.joinToString(", ") { block(it, ids) }
        return "[gd_resource type=\"SpriteFrames\" load_steps=${ids.size + 1} format=3]\n\n" +
            "$resources\n[resource]\nanimations = [$blocks]\n"
    }

    private fun resPath(file: String, resRoot: String): String {
        if (resRoot.isEmpty()) return "res://$file"
        require(file.startsWith("$resRoot/")) {
            "The frame '$file' is outside the Godot project folder '$resRoot'"
        }
        return "res://" + file.removePrefix("$resRoot/")
    }

    private fun block(animation: GodotAnimation, ids: Map<String, String>): String {
        val speed = GodotSpeed.of(animation.frames.map { it.durationMs }, animation.chosenSpeed)
        val frames = animation.frames.joinToString(", ") { frame ->
            val units = BigDecimal.valueOf(speed.toLong() * frame.durationMs, MS_SCALE)
            "{ \"duration\": ${float(units)}, \"texture\": ExtResource(\"${ids.getValue(frame.file)}\") }"
        }
        return "{\n\"frames\": [$frames],\n\"loop\": ${animation.loop},\n" +
            "\"name\": &\"${animation.name}\",\n\"speed\": ${float(BigDecimal.valueOf(speed.toLong()))}\n}"
    }

    /** The shortest exact decimal of [value] with at least one fraction digit. */
    private fun float(value: BigDecimal): String {
        val plain = value.stripTrailingZeros().toPlainString()
        return if ('.' in plain) plain else "$plain.0"
    }
}
