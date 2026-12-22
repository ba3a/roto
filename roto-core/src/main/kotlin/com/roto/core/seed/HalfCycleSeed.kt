package com.roto.core.seed

import com.roto.core.image.IndexedRaster
import com.roto.core.palette.HexColor
import com.roto.core.palette.Ramp
import com.roto.core.palette.RampSet
import com.roto.core.publish.Mirror
import com.roto.core.variant.RampSwap
import com.roto.core.variant.RampSwapPair
import java.math.BigInteger

private const val PERCENT = 100

/**
 * The second half of a walk made from the first: a frame's art comes from its partner half a cycle
 * away, with near and far limb colours exchanged or the canvas mirrored.
 */
object HalfCycleSeed {

    /** The frame half a cycle from [frame] in a loop of [count] frames. */
    fun partner(frame: Int, count: Int): Int = (frame + count / 2) % count

    /**
     * Why a clip with these [drafts], one per key frame with [empty] as background, cannot be seeded
     * [way], or null when it can. Only a swap reads [pairs].
     */
    fun skipReason(
        drafts: List<IndexedRaster>,
        empty: Int,
        loop: Boolean,
        way: HalfCycle,
        pairs: List<LimbPair>,
    ): String? = when {
        !loop -> "the clip does not loop"
        drafts.size % 2 != 0 -> "the clip has an odd number of key frames (${drafts.size})"
        way == HalfCycle.SWAP && pairs.isEmpty() -> "no ramp pairs are chosen"
        else -> differing(drafts, empty, way == HalfCycle.FLIP)
    }

    /** [art] mirrored as a mirrored publish would be. */
    fun flip(art: IndexedRaster): IndexedRaster = Mirror.flip(art)

    /**
     * [art] with the far limb colours made near everywhere, and the near ones made far where [near]
     * marks them, everywhere without a mark. [transparent] is the empty index of [art] and [near].
     */
    fun swap(
        art: IndexedRaster,
        near: IndexedRaster?,
        limbs: LimbSwap,
        palette: List<Int>,
        transparent: Int,
    ): IndexedRaster = IndexedRaster.of(art.width, art.height) { x, y ->
        val index = art[x, y]
        if (index == transparent) return@of index
        val colour = palette[index]
        val marked = near == null || near[x, y] != transparent
        val changed = limbs.toNear(colour) ?: if (marked) limbs.toFar(colour) else null
        if (changed == null) index else indexOf(changed, palette, transparent)
    }

    private fun indexOf(colour: Int, palette: List<Int>, transparent: Int): Int =
        requireNotNull(palette.indices.firstOrNull { it != transparent && palette[it] == colour }) {
            "${HexColor.format(colour)} is not in the file's palette. Render the clip again first"
        }

    /** The refusal when the mean overlap of the two halves is under the rule, in exact fractions. */
    private fun differing(drafts: List<IndexedRaster>, empty: Int, mirrored: Boolean): String? {
        val pairs = drafts.size / 2
        var numerator = BigInteger.ZERO
        var denominator = BigInteger.ONE
        repeat(pairs) { i ->
            val other = drafts[i + pairs].let { if (mirrored) flip(it) else it }
            val (shared, either) = overlap(drafts[i], other, empty)
            numerator = numerator * either + shared * denominator
            denominator *= either
        }
        val percent = numerator * PERCENT.toBigInteger() / (denominator * pairs.toBigInteger())
        if (percent >= SeedRules.MIN_OVERLAP_PERCENT.toBigInteger()) return null
        return "The two halves differ ($percent %). Check Steps per cycle"
    }

    /** The pixels both silhouettes cover, over those either covers; two empty ones are the same. */
    private fun overlap(a: IndexedRaster, b: IndexedRaster, empty: Int): Pair<BigInteger, BigInteger> {
        var shared = 0L
        var either = 0L
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                val first = a[x, y] != empty
                val second = b[x, y] != empty
                if (first && second) shared++
                if (first || second) either++
            }
        }
        return if (either == 0L) BigInteger.ONE to BigInteger.ONE else shared.toBigInteger() to either.toBigInteger()
    }
}

/**
 * The colour maps of a swap: far to near and near to far, built from the [ramps] the [pairs] name.
 * Refuses a missing ramp, a colour in both a near and a far ramp that does not stay as it is, and a
 * colour two pairs map differently, since its side is then unknown.
 */
class LimbSwap(ramps: RampSet, pairs: List<LimbPair>) {

    private val nearToFar = RampSwap(ramps, pairs.map { RampSwapPair(it.near, it.far) })
    private val farToNear = RampSwap(ramps, pairs.map { RampSwapPair(it.far, it.near) })

    init {
        val near = sides(ramps, pairs.map { RampSwapPair(it.near, it.far) })
        val far = sides(ramps, pairs.map { RampSwapPair(it.far, it.near) })
        near.keys.filter { it in far }.forEach { colour ->
            val targets = (near.getValue(colour) + far.getValue(colour)).map { it.second }
            require(targets.all { it == colour }) {
                val names = listOf(near, far).map { it.getValue(colour).first().first.name }
                "${HexColor.format(colour)} is in both ramp '${names[0]}' and ramp '${names[1]}', " +
                    "so its side is unknown"
            }
        }
        (near.entries + far.entries).forEach { (colour, uses) ->
            require(uses.map { it.second }.distinct().size == 1) {
                val names = uses.map { it.first.name }.distinct().joinToString()
                "The ramp pairs change ${HexColor.format(colour)} of $names in different ways"
            }
        }
    }

    /** The near colour [argb] becomes, or null when it is not a far colour that changes. */
    fun toNear(argb: Int): Int? = farToNear.map(argb).takeIf { it != argb }

    /** The far colour [argb] becomes, or null when it is not a near colour that changes. */
    fun toFar(argb: Int): Int? = nearToFar.map(argb).takeIf { it != argb }

    /** Every colour of the swaps' source ramps, with what each pair that holds it makes of it. */
    private fun sides(ramps: RampSet, swaps: List<RampSwapPair>): Map<Int, List<Pair<Ramp, Int>>> =
        swaps.flatMap { swap ->
            val one = RampSwap(ramps, listOf(swap))
            val from = requireNotNull(ramps.ramp(swap.from))
            from.colors.map { colour -> colour to (from to one.map(colour)) }
        }.groupBy({ it.first }, { it.second })
}
