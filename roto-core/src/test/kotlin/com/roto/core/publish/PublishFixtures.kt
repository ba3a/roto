package com.roto.core.publish

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.handoff.HandoffFrame
import com.roto.core.handoff.HandoffMerge
import com.roto.core.handoff.HandoffRender
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Palette
import com.roto.core.profile.Clip
import com.roto.core.profile.ProfileFolder
import com.roto.core.project.Canvas
import java.nio.file.Files

internal val publishedRed = Argb.of(200, 30, 30)

private val palette = Palette(listOf(Argb.of(0, 0, 0), publishedRed, Argb.of(255, 255, 255)))

/** A handoff in [folder] for [clip] with [durations], the first [paintedFrames] painted: a red block left of centre. */
internal fun writeHandoff(
    folder: ProfileFolder,
    canvas: Canvas,
    clip: Clip,
    durations: List<Int>,
    paintedFrames: Int = durations.size,
) {
    fun blank() = IndexedRaster(canvas.width, canvas.height)
    val frameRenders = durations.map { HandoffFrame(it, blank(), blank()) }
    val render = HandoffRender(palette, canvas.width, canvas.height, frameRenders)
    val sprite = HandoffMerge.merge(null, render)
    val block = IndexedRaster.of(6, 10) { _, _ -> 2 }
    val frames = sprite.frames.mapIndexed { index, frame ->
        if (index < paintedFrames) frame.copy(cels = frame.cels + AseCel(2, block, x = 2, y = 45)) else frame
    }
    Files.createDirectories(folder.handoffFolder)
    AseCodec.write(sprite.copy(frames = frames), folder.handoffFile(clip))
}
