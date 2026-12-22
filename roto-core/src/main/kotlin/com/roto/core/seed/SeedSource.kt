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
 * One drawing of a part: a cel with pixels on its layer.
 *
 * @property image the drawing at canvas size
 * @property faded whether it is on a cel at reduced opacity
 */
class PartPose(val image: IndexedRaster, val faded: Boolean)

/**
 * A layer `part <name>` of the artist's.
 *
 * @property name the part's name, without `part`
 * @property poses the drawing on each frame, or null where the layer holds no pixels
 */
class SeedPart(val name: String, val poses: List<PartPose?>)

/**
 * What seeding reads from a handoff, once: per frame the art, the draft and the artist's `near` and
 * `part` marker layers. An earlier seed is never read.
 *
 * @property palette the file's palette
 * @property transparentIndex the palette entry that is empty
 * @property frames the frames in order
 * @property parts the part layers, bottom to top
 */
class SeedSource(
    val palette: List<Int>,
    val transparentIndex: Int,
    val frames: List<SeedFrame>,
    val parts: List<SeedPart>,
) {

    /** Reading a sprite. */
    companion object {

        /** The marker layer over the near limbs; its name ignores case and outer spaces. */
        const val NEAR = "near"

        /** The first word of a part's marker layer; names ignore case and outer spaces. */
        private const val PART = "part"

        /** Whether [sprite] has a part layer with a cel that holds pixels, so it can be seeded without art. */
        fun holdsPart(sprite: AseSprite): Boolean = sprite.layers.indices.any { layer ->
            partName(sprite.layers[layer].name) != null &&
                sprite.frames.any { holds(sprite, image(sprite, it, layer)) }
        }

        /** The names of the part layers of [sprite], bottom to top, with or without cels. */
        fun partNames(sprite: AseSprite): List<String> = sprite.layers.mapNotNull { partName(it.name) }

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
                    faded = faded(frame, art),
                )
            }
            return SeedSource(sprite.palette, sprite.transparentIndex, frames, parts(sprite))
        }

        private fun parts(sprite: AseSprite): List<SeedPart> {
            val named = sprite.layers.map { partName(it.name) }
                .mapIndexedNotNull { layer, name -> name?.let { it to layer } }
            named.groupBy { it.first.lowercase() }.forEach { (name, found) ->
                require(found.size == 1) { "The handoff has ${found.size} layers named '$PART $name'; keep one" }
            }
            return named.map { (name, layer) ->
                val poses = sprite.frames.map { frame ->
                    val image = image(sprite, frame, layer)
                    if (holds(sprite, image)) PartPose(image, faded(frame, layer)) else null
                }
                SeedPart(name, poses)
            }
        }

        /** The name after `part` of a part layer called [layer], or null when it is no part layer. */
        private fun partName(layer: String): String? {
            val words = layer.trim().split(Regex("\\s+"), limit = 2)
            return words.getOrNull(1)?.takeIf { words.first().equals(PART, ignoreCase = true) }
        }

        private fun faded(frame: AseFrame, layer: Int): Boolean =
            frame.cels.any { it.layerIndex == layer && it.opacity < Argb.OPAQUE_ALPHA }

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
