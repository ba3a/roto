package com.roto.core.seed

import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Ramp
import com.roto.core.palette.RampSet
import com.roto.core.seed.SeedFixtures.FLIP
import com.roto.core.seed.SeedFixtures.PALETTE
import com.roto.core.seed.SeedFixtures.RAMPS
import com.roto.core.seed.SeedFixtures.SWAP
import com.roto.core.seed.SeedFixtures.art
import com.roto.core.seed.SeedFixtures.near
import com.roto.core.seed.SeedFixtures.raster
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class HalfCycleSeedTest {

    private fun skip(drafts: List<IndexedRaster>, empty: Int, loop: Boolean, settings: SeedSettings) =
        HalfCycleSeed.skipReason(drafts, empty, loop, requireNotNull(settings.halfCycle), settings.pairs)

    private fun swap(ramps: RampSet = RAMPS, pairs: List<LimbPair> = SWAP.pairs) = LimbSwap(ramps, pairs)

    private fun apply(art: IndexedRaster, near: IndexedRaster?, limbs: LimbSwap = swap()) =
        HalfCycleSeed.swap(art, near, limbs, PALETTE, transparent = 0)

    @Test
    fun `the partner is half a cycle away, in both directions`() {
        assertEquals(listOf(4, 5, 6, 7, 0, 1, 2, 3), (0..7).map { HalfCycleSeed.partner(it, 8) })
    }

    @Test
    fun `swap with a near mark exchanges the legs and keeps the torso`() {
        assertEquals(art(4), apply(art(0), near(0)))
        assertEquals(art(0), apply(art(4), near(4)))
    }

    @Test
    fun `swap without a mark changes every near colour`() {
        assertEquals(raster("..44..", "......", ".3..1.", "4....2"), apply(art(0), near = null))
    }

    @Test
    fun `flip mirrors the canvas and changes no colour`() {
        assertEquals(raster("..22..", "......", ".3..1.", "4....2"), HalfCycleSeed.flip(art(0)))
    }

    @Test
    fun `an odd number of key frames, a clip that does not loop and a swap with no pairs are skipped`() {
        val drafts = List(8) { art(it) }

        assertNull(skip(drafts, 0, loop = true, SWAP))
        assertContains(skip(drafts.take(5), 0, loop = true, SWAP).orEmpty(), "odd number")
        assertContains(skip(drafts, 0, loop = false, SWAP).orEmpty(), "does not loop")
        assertContains(skip(drafts, 0, true, SeedSettings(HalfCycle.SWAP)).orEmpty(), "pairs")
    }

    /** A 10x10 draft with its first [pixels] pixels filled. */
    private fun filled(pixels: Int) = IndexedRaster.of(10, 10) { x, y -> if (y * 10 + x < pixels) 1 else 0 }

    @Test
    fun `halves that overlap by 70 percent pass and by just under do not`() {
        assertNull(skip(listOf(filled(100), filled(70)), 0, loop = true, SWAP))

        assertEquals(
            "The two halves differ (69 %). Check Steps per cycle",
            skip(listOf(filled(100), filled(69)), 0, loop = true, SWAP),
        )
    }

    @Test
    fun `the overlap is the mean over the pairs, and an empty pair counts as whole`() {
        // Pairs 40 % and 100 %: a mean of exactly 70 %.
        val drafts = listOf(filled(100), filled(0), filled(40), filled(0))

        assertNull(skip(drafts, 0, loop = true, SWAP))
    }

    @Test
    fun `flip compares one silhouette mirrored`() {
        val drafts = listOf(raster("11...."), raster("....11"))

        assertNull(skip(drafts, 0, loop = true, FLIP))
        assertContains(skip(drafts, 0, loop = true, SWAP).orEmpty(), "(0 %)")
    }

    @Test
    fun `a pair naming a missing ramp is refused by name`() {
        val error = assertFailsWith<IllegalArgumentException> { swap(pairs = listOf(LimbPair("trousers", "boots"))) }

        assertContains(error.message.orEmpty(), "'boots'")
    }

    @Test
    fun `a colour in both sides that does not map to itself is refused with the ramps`() {
        val ramps = RampSet(
            ramps = listOf(
                Ramp("near", listOf(SeedFixtures.NEAR_DARK, SeedFixtures.NEAR_LIGHT)),
                Ramp("far", listOf(SeedFixtures.FAR_DARK, SeedFixtures.NEAR_DARK)),
            ),
        )

        val error = assertFailsWith<IllegalArgumentException> { swap(ramps, listOf(LimbPair("near", "far"))) }

        assertContains(error.message.orEmpty(), "#28285a")
        assertContains(error.message.orEmpty(), "'near'")
        assertContains(error.message.orEmpty(), "'far'")
    }

    @Test
    fun `a shared colour that maps to itself is accepted and stays`() {
        val outline = Argb.of(0, 0, 0)
        val ramps = RampSet(
            ramps = listOf(
                Ramp("near", listOf(outline, SeedFixtures.NEAR_LIGHT)),
                Ramp("far", listOf(outline, SeedFixtures.FAR_LIGHT)),
            ),
        )
        val palette = listOf(Argb.TRANSPARENT, outline, SeedFixtures.NEAR_LIGHT, SeedFixtures.FAR_LIGHT)

        val swapped = HalfCycleSeed.swap(
            raster("123."),
            null,
            swap(ramps, listOf(LimbPair("near", "far"))),
            palette,
            transparent = 0,
        )

        assertEquals(raster("132."), swapped)
    }

    @Test
    fun `a colour two pairs map differently is refused`() {
        val extra = RAMPS.copy(ramps = RAMPS.ramps + Ramp("boots", listOf(Argb.of(1, 1, 1), Argb.of(200, 200, 200))))

        val error = assertFailsWith<IllegalArgumentException> {
            swap(extra, SWAP.pairs + LimbPair("trousers", "boots"))
        }

        assertContains(error.message.orEmpty(), "#28285a")
    }

    @Test
    fun `a mapped colour the file's palette lacks asks for a render`() {
        val error = assertFailsWith<IllegalArgumentException> {
            HalfCycleSeed.swap(raster("1"), null, swap(), PALETTE.take(3), transparent = 0)
        }

        assertContains(error.message.orEmpty(), "Render the clip again first")
    }

    @Test
    fun `a limb pair needs two different ramps`() {
        assertFailsWith<IllegalArgumentException> { LimbPair("a", "a") }
        assertFailsWith<IllegalArgumentException> { LimbPair(" ", "a") }
        assertFailsWith<IllegalArgumentException> { LimbPair("a", "") }
    }
}
