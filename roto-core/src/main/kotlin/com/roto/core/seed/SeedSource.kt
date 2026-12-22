package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseSprite
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.publish.ArtFrames

/**
 * One frame of a handoff as seeding reads it: canvas-size layers in the file's palette indices, empty
 * pixels holding its transparent index.
 *
 * @property art what the artist painted, or null when the frame has no art yet
 * @property draft the draft
 * @property near the artist's mark over the near limbs, or null when the frame has none
 * @property faded whether the art is on a cel at reduced opacity
 */
class SeedFrame(val art: IndexedRaster?, val draft: IndexedRaster, val near: IndexedRaster?, val faded: Boolean)

/**
 * What seeding reads from a handoff, once: per frame the art, the draft and the artist's `near` marker
 * layer. An earlier seed is never read.
 *
 * @property palette the file's palette
 * @property transparentIndex the palette entry that is empty
 * @property frames the frames in order
 */
class SeedSource(val palette: List<Int>, val transparentIndex: Int, val frames: List<SeedFrame>) {

    /** Reading a sprite. */
    companion object {

        /** The marker layer over the near limbs; its name ignores case and outer spaces. */
        const val NEAR = "near"

        /**
         * Reads [sprite], the handoff of [clip]. A missing `art` or `draft` layer, or two marker layers
         * of one name, is an [IllegalArgumentException].
         */
        fun read(sprite: AseSprite, clip: String): SeedSource {
            val painted = ArtFrames.readPartial(sprite, clip).map { it != null }
            val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
            val draft = sprite.layers.indexOfFirst { it.name == HandoffMerge.DRAFT }
            require(draft >= 0) { "The handoff of $clip has no '${HandoffMerge.DRAFT}' layer" }
            val near = marker(sprite, NEAR)
            val frames = sprite.frames.mapIndexed { index, frame ->
                SeedFrame(
                    art = if (painted[index]) image(sprite, frame, art) else null,
                    draft = image(sprite, frame, draft),
                    near = near?.let { image(sprite, frame, it) }?.takeIf { mark -> holds(sprite, mark) },
                    faded = frame.cels.any { it.layerIndex == art && it.opacity < Argb.OPAQUE_ALPHA },
                )
            }
            return SeedSource(sprite.palette, sprite.transparentIndex, frames)
        }

        private fun marker(sprite: AseSprite, name: String): Int? {
            val found = sprite.layers.indices.filter { sprite.layers[it].name.trim().equals(name, ignoreCase = true) }
            require(found.size <= 1) { "The handoff has ${found.size} layers named '$name'; keep one" }
            return found.firstOrNull()
        }

        /** Layer [layer] of [frame] at canvas size; a transparent colour counts as empty. */
        private fun image(sprite: AseSprite, frame: AseFrame, layer: Int): IndexedRaster {
            val empty = sprite.transparentIndex
            val raster = IndexedRaster.of(sprite.width, sprite.height) { _, _ -> empty }
            frame.cels.filter { it.layerIndex == layer }.forEach { place(it, sprite, raster) }
            return raster
        }

        private fun place(cel: AseCel, sprite: AseSprite, raster: IndexedRaster) {
            for (y in 0 until cel.image.height) {
                for (x in 0 until cel.image.width) {
                    val index = cel.image[x, y]
                    val visible = index != sprite.transparentIndex && Argb.alpha(sprite.palette[index]) != 0
                    if (visible && raster.contains(cel.x + x, cel.y + y)) raster[cel.x + x, cel.y + y] = index
                }
            }
        }

        private fun holds(sprite: AseSprite, image: IndexedRaster): Boolean =
            image.toByteArray().any { (it.toInt() and IndexedRaster.MAX_INDEX) != sprite.transparentIndex }
    }
}
