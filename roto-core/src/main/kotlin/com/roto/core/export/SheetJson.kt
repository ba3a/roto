package com.roto.core.export

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement

private const val APP = "Roto"
private const val PIXEL_FORMAT = "RGBA8888"
private const val SHEET_SCALE = "1"
private const val DIRECTION = "forward"

/** How a sheet's JSON holds its frames. */
@Serializable
enum class SheetLayout {
    /** A list in play order. */
    @SerialName("array")
    ARRAY,

    /** An object keyed by file name, in play order. */
    @SerialName("hash")
    HASH,
}

/**
 * A sheet's description in the Aseprite sheet format. It holds no key that format lacks, as strict
 * readers exist. Roto writes it and never reads it back.
 *
 * @property frames where each frame is
 * @property meta what the sheet is
 */
@Serializable
data class SheetJson(val frames: SheetFrames, val meta: SheetMeta) {

    /** Descriptions of packed sheets. */
    companion object {
        /** The description of [sheet], whose picture is the file [image] relative to the JSON file. */
        fun of(sheet: PackedSheet, image: String, layout: SheetLayout = SheetLayout.ARRAY): SheetJson {
            val frames = when (layout) {
                SheetLayout.ARRAY -> SheetFrames.Listed(sheet.frames.map(::listed))
                SheetLayout.HASH -> SheetFrames.Keyed(sheet.frames.associate { it.filename to keyed(it) })
            }
            val meta = SheetMeta(
                app = APP,
                version = RotoVersion.value,
                image = image,
                format = PIXEL_FORMAT,
                size = SheetSize(sheet.image.width, sheet.image.height),
                scale = SHEET_SCALE,
                frameTags = sheet.tags.map { SheetFrameTag(it.name, it.from, it.to, DIRECTION) },
            )
            return SheetJson(frames, meta)
        }

        private fun listed(frame: SheetFrame): SheetListedFrame {
            val cell = keyed(frame)
            return SheetListedFrame(
                filename = frame.filename,
                frame = cell.frame,
                rotated = cell.rotated,
                trimmed = cell.trimmed,
                spriteSourceSize = cell.spriteSourceSize,
                sourceSize = cell.sourceSize,
                duration = cell.duration,
            )
        }

        private fun keyed(frame: SheetFrame): SheetKeyedFrame =
            SheetKeyedFrame(
                frame = SheetRect(frame.x, frame.y, frame.width, frame.height),
                rotated = false,
                trimmed = false,
                spriteSourceSize = SheetRect(0, 0, frame.width, frame.height),
                sourceSize = SheetSize(frame.width, frame.height),
                duration = frame.durationMs,
            )
    }
}

/** The frames of a [SheetJson], in the shape its [SheetLayout] gives them. */
@Serializable(with = SheetFramesSerializer::class)
sealed interface SheetFrames {

    /**
     * The [SheetLayout.ARRAY] shape.
     *
     * @property frames the frames in play order
     */
    data class Listed(val frames: List<SheetListedFrame>) : SheetFrames

    /**
     * The [SheetLayout.HASH] shape.
     *
     * @property frames the frames by file name, iterating in play order
     */
    data class Keyed(val frames: Map<String, SheetKeyedFrame>) : SheetFrames
}

/** Writes [SheetFrames] as the bare list or object, with nothing that names the shape. */
internal object SheetFramesSerializer : KSerializer<SheetFrames> {
    private val listed = ListSerializer(SheetListedFrame.serializer())
    private val keyed = MapSerializer(String.serializer(), SheetKeyedFrame.serializer())

    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun serialize(encoder: Encoder, value: SheetFrames) = when (value) {
        is SheetFrames.Listed -> encoder.encodeSerializableValue(listed, value.frames)
        is SheetFrames.Keyed -> encoder.encodeSerializableValue(keyed, value.frames)
    }

    override fun deserialize(decoder: Decoder): SheetFrames =
        throw SerializationException("Roto writes sheet JSON and does not read it")
}

/**
 * A frame of the list shape.
 *
 * @property filename the frame's name
 * @property frame its cell in the sheet
 * @property rotated whether the cell is turned
 * @property trimmed whether the frame's empty border is cut off
 * @property spriteSourceSize the part of the source frame the cell holds
 * @property sourceSize the size of the source frame
 * @property duration how long the frame shows, in milliseconds
 */
@Serializable
data class SheetListedFrame(
    val filename: String,
    val frame: SheetRect,
    val rotated: Boolean,
    val trimmed: Boolean,
    val spriteSourceSize: SheetRect,
    val sourceSize: SheetSize,
    val duration: Int,
)

/**
 * A frame of the keyed shape, whose key is its name.
 *
 * @property frame its cell in the sheet
 * @property rotated whether the cell is turned
 * @property trimmed whether the frame's empty border is cut off
 * @property spriteSourceSize the part of the source frame the cell holds
 * @property sourceSize the size of the source frame
 * @property duration how long the frame shows, in milliseconds
 */
@Serializable
data class SheetKeyedFrame(
    val frame: SheetRect,
    val rotated: Boolean,
    val trimmed: Boolean,
    val spriteSourceSize: SheetRect,
    val sourceSize: SheetSize,
    val duration: Int,
)

/**
 * A rectangle in pixels.
 *
 * @property x the left edge
 * @property y the top edge
 * @property w the width
 * @property h the height
 */
@Serializable
data class SheetRect(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * A size in pixels.
 *
 * @property w the width
 * @property h the height
 */
@Serializable
data class SheetSize(val w: Int, val h: Int)

/**
 * What a sheet is.
 *
 * @property app the program that wrote it
 * @property version that program's version
 * @property image the sheet's picture, relative to the JSON file
 * @property format the pixel format
 * @property size the picture's size
 * @property scale the factor the frames are drawn at
 * @property frameTags the animations
 */
@Serializable
data class SheetMeta(
    val app: String,
    val version: String,
    val image: String,
    val format: String,
    val size: SheetSize,
    val scale: String,
    val frameTags: List<SheetFrameTag>,
)

/**
 * One animation of a sheet.
 *
 * @property name its name
 * @property from the index of its first frame
 * @property to the index of its last frame, inclusive
 * @property direction the order its frames play in
 */
@Serializable
data class SheetFrameTag(val name: String, val from: Int, val to: Int, val direction: String)
