package com.roto.core.export

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Palette
import java.io.ByteArrayOutputStream

/**
 * Writes an indexed `.ase` file to edit in Aseprite or LibreSprite: one layer, `art`, one cel per frame
 * at the frame's duration. Palette entry 0 is transparent and holds every pixel with alpha 0; [palette]
 * follows, then the colours the frames hold beyond it in order of first appearance, each with its own
 * alpha. Nothing is quantised. The file holds no tag, so whether the animation loops is not kept.
 *
 * More than 256 palette entries, or a frame longer than the format's 65535 ms, is refused with an
 * [IllegalArgumentException].
 *
 * @property palette the project palette
 */
class AseEncoder(private val palette: Palette) : AnimationEncoder {

    override fun encode(frames: ExportFrames, options: AnimationOptions): ByteArray {
        val prepared = ExportPreparation.prepare(frames, options)
        // Entry 0 is always transparent: the editors show it so on the layer, background or not.
        val table = ExportColourTable(palette, transparent = true, frames.name, "an .ase file", ::visibleOrNull)
        val first = prepared.frames.first().image
        val aseFrames = prepared.frames.map { frame ->
            val indices = IndexedRaster.fromByteArray(first.width, first.height, table.indices(frame.image))
            AseFrame(frame.durationMs, listOf(AseCel(0, indices)))
        }
        val sprite = AseSprite(first.width, first.height, table.entries.toList(), listOf(AseLayer(LAYER)), aseFrames)
        return ByteArrayOutputStream().also { AseCodec.write(sprite, it) }.toByteArray()
    }
}

private const val LAYER = HandoffMerge.ART

/** [pixel] as an `.ase` palette stores it: transparent at alpha 0, otherwise exactly as it is. */
private fun visibleOrNull(pixel: Int): Int? = if (Argb.alpha(pixel) == 0) null else pixel
