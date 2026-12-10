package com.roto.core.export

/**
 * An animated file format Roto exports.
 *
 * @property extension the file name extension, without the dot
 * @property needsFfmpeg whether writing the format runs `ffmpeg`
 */
enum class AnimationFormat(val extension: String, val needsFfmpeg: Boolean) {
    /** Animated GIF. */
    GIF("gif", needsFfmpeg = false),

    /** Animated PNG. A reader without APNG shows its first frame. */
    APNG("png", needsFfmpeg = false),

    /** Lossless animated WebP, written through `ffmpeg`: the same bytes only with the same `ffmpeg` version. */
    WEBP("webp", needsFfmpeg = true),

    /** Indexed Aseprite file, one layer, to edit in Aseprite or LibreSprite. It does not keep the loop flag. */
    ASE("ase", needsFfmpeg = false),
}
