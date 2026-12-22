package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.IndexedRaster
import com.roto.core.io.AtomicFile
import com.roto.core.palette.RampSet
import com.roto.core.profile.Clip
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * Seeds a handoff file: rebuilds its [HandoffMerge.SEED] layer, locked, directly above the draft, and
 * leaves every other layer's cels, positions, flags and order and the tags as they were. The layer
 * exists only when a frame is seeded. The file is written atomically, and only if it still holds the
 * bytes that were read; an unreadable file is never written.
 */
object SeedWriter {

    /**
     * Seeds [file], the handoff of [clip], and reports what was done. [lenders] are the other clips it
     * may borrow parts from. [beforeCheck] runs after the new
     * file is written and before the old one is compared with what was read.
     */
    internal fun write(
        file: Path,
        clip: Clip,
        ramps: () -> RampSet,
        lenders: List<Lender> = emptyList(),
        beforeCheck: () -> Unit = {},
    ): SeedReport {
        val read = Files.readAllBytes(file)
        val sprite = AseCodec.read(ByteArrayInputStream(read))
        val source = SeedSource.read(sprite, clip.id)
        val result = Seeder.seed(clip.id, source, clip.seed, ramps, clip.loop) {
            PartLibrary.borrow(sprite, lenders)
        }
        val seeded = withSeed(sprite, result.images)
        if (seeded == sprite) return result.report
        val unchanged = {
            beforeCheck()
            if (!Files.readAllBytes(file).contentEquals(read)) {
                throw SeedException("The handoff changed while seeding; seed again")
            }
        }
        AtomicFile.write(file, unchanged) { AseCodec.write(seeded, it) }
        return result.report
    }

    /** [sprite] with its seed layer replaced by one holding [images], or removed when they are all null. */
    private fun withSeed(sprite: AseSprite, images: List<IndexedRaster?>): AseSprite {
        val kept = sprite.layers.indices.filter { sprite.layers[it].name != HandoffMerge.SEED }
        val layers = kept.map { sprite.layers[it] }.toMutableList()
        val seed = layers.indexOfFirst { it.name == HandoffMerge.DRAFT } + 1
        val seeding = images.any { it != null }
        if (seeding) layers.add(seed, AseLayer(HandoffMerge.SEED, editable = false))
        val frames = sprite.frames.mapIndexed { index, frame ->
            val cels = frame.cels.filter { it.layerIndex in kept }.map { cel ->
                val layer = kept.indexOf(cel.layerIndex)
                cel.copy(layerIndex = if (seeding && layer >= seed) layer + 1 else layer)
            }.toMutableList()
            images[index]?.let { image ->
                val above = cels.indexOfFirst { it.layerIndex > seed }
                cels.add(if (above < 0) cels.size else above, AseCel(seed, image))
            }
            frame.copy(cels = cels)
        }
        return sprite.copy(layers = layers, frames = frames)
    }
}
