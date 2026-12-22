package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Ramp
import com.roto.core.palette.RampSet

/**
 * A synthetic walk of 8 key frames on a 6x4 canvas. Row 0 is the torso, in a near trousers colour; rows
 * 2 and 3 hold the near leg on one side and the far leg on the other, exchanging sides after half a cycle.
 */
internal object SeedFixtures {

    val NEAR_DARK = Argb.of(40, 40, 90)
    val NEAR_LIGHT = Argb.of(90, 90, 170)
    val FAR_DARK = Argb.of(20, 20, 40)
    val FAR_LIGHT = Argb.of(50, 50, 80)

    /** Palette entry 0 is transparent; 1 and 2 are the near colours, 3 and 4 the far ones. */
    val PALETTE = listOf(Argb.TRANSPARENT, NEAR_DARK, NEAR_LIGHT, FAR_DARK, FAR_LIGHT)

    val RAMPS = RampSet(
        ramps = listOf(
            Ramp("trousers", listOf(NEAR_DARK, NEAR_LIGHT)),
            Ramp("trousers_far", listOf(FAR_DARK, FAR_LIGHT)),
        ),
    )

    val SWAP = SeedSettings(HalfCycle.SWAP, listOf(LimbPair("trousers", "trousers_far")))
    val FLIP = SeedSettings(HalfCycle.FLIP, SWAP.pairs)

    const val FRAMES = 8
    const val WIDTH = 6
    const val HEIGHT = 4

    /** Rows of digits as palette indices, `.` empty. */
    fun raster(vararg rows: String): IndexedRaster =
        IndexedRaster.of(rows.first().length, rows.size) { x, y -> rows[y][x].let { if (it == '.') 0 else it - '0' } }

    /** The art of frame [index]: the near leg is on the left in the first half, on the right in the second. */
    fun art(index: Int): IndexedRaster = if (index % FRAMES < FRAMES / 2) {
        raster("..22..", "......", ".1..3.", "2....4")
    } else {
        raster("..22..", "......", ".3..1.", "4....2")
    }

    /** The near mark of frame [index]: a rough stroke over its near leg. */
    fun near(index: Int): IndexedRaster = if (index % FRAMES < FRAMES / 2) {
        raster("......", "......", "11....", "11....")
    } else {
        raster("......", "......", "....11", "....11")
    }

    /** A handoff whose [painted] frames hold art and, when [marked], a near stroke. */
    fun sprite(painted: List<Int> = (0..3).toList(), marked: Boolean = true, frames: Int = FRAMES): AseSprite {
        val layers = listOf("reference", "draft", "art", "near").map { AseLayer(it) }
        return AseSprite(
            WIDTH,
            HEIGHT,
            PALETTE,
            layers,
            List(frames) { index ->
                val cels = mutableListOf(AseCel(1, art(index)))
                if (index in painted) {
                    cels += AseCel(2, art(index))
                    if (marked) cels += AseCel(3, near(index))
                }
                AseFrame(100, cels)
            },
        )
    }

    /** The seed cel of each frame of [sprite], or null. */
    fun seeds(sprite: AseSprite): List<IndexedRaster?> {
        val layer = sprite.layers.indexOfFirst { it.name == HandoffMerge.SEED }
        return sprite.frames.map { frame -> frame.cels.firstOrNull { it.layerIndex == layer }?.image }
    }
}
