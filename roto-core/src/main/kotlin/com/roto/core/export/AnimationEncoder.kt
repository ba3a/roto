package com.roto.core.export

/** Writes an animation as the bytes of one file. The same input gives the same bytes. */
interface AnimationEncoder {

    /** The file holding [frames], prepared as [options] ask. */
    fun encode(frames: ExportFrames, options: AnimationOptions): ByteArray
}
