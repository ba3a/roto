package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.image.IndexedRaster
import com.roto.core.seed.SeedFixtures.FLIP
import com.roto.core.seed.SeedFixtures.RAMPS
import com.roto.core.seed.SeedFixtures.SWAP
import com.roto.core.seed.SeedFixtures.art
import com.roto.core.seed.SeedFixtures.raster
import com.roto.core.seed.SeedFixtures.sprite
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SeederTest {

    private fun seed(source: SeedSource, settings: SeedSettings = SWAP, loop: Boolean = true) =
        Seeder.seed("walk_EAST", source, settings, { RAMPS }, loop)

    private fun source(sprite: AseSprite) = SeedSource.read(sprite, "walk_EAST")

    @Test
    fun `an 8 frame walk with 4 painted frames gets 4 seeds, by swap or flip`() {
        listOf(SWAP, FLIP).forEach { way ->
            val result = seed(source(sprite()), way)

            assertEquals(List(4) { null } + (4..7).map { art(it) }, result.images)
            assertEquals(listOf("walk_EAST: 4 of 8 frames seeded: 4 half-cycle"), result.report.lines)
        }
    }

    @Test
    fun `either half may be painted first`() {
        val result = seed(source(sprite(painted = listOf(4, 5, 6, 7))))

        assertEquals((0..3).map { art(it) } + List(4) { null }, result.images)
    }

    @Test
    fun `painted frames are never seeded and frames with no seed are named`() {
        val result = seed(source(sprite(painted = listOf(0, 4, 1))))

        assertEquals(listOf(null, null, null, null, null, art(5), null, null), result.images)
        assertEquals(
            listOf("walk_EAST: 1 of 8 frames seeded: 1 half-cycle", "  no seed on frames 3, 4, 7, 8"),
            result.report.lines,
        )
    }

    @Test
    fun `a partner with no near mark is named`() {
        val result = seed(source(sprite(marked = false)))

        assertContains(result.report.lines, "  no near mark on frames 1, 2, 3, 4: every near colour changed")
    }

    @Test
    fun `every frame painted is nothing to seed`() {
        val result = seed(source(sprite(painted = (0..7).toList())))

        assertEquals(List(8) { null }, result.images)
        assertEquals(listOf("walk_EAST: Nothing to seed"), result.report.lines)
    }

    @Test
    fun `a skipped half-cycle gives its reason`() {
        val result = seed(source(sprite()), loop = false)

        assertEquals("walk_EAST: 0 of 8 frames seeded", result.report.lines.first())
        assertContains(result.report.lines, "  half-cycle skipped: the clip does not loop")
        val off = seed(source(sprite()), SeedSettings(pairs = SWAP.pairs))
        assertContains(off.report.lines, "  half-cycle skipped: it is off for this clip")
    }

    @Test
    fun `art at reduced opacity is seeded and reported`() {
        val base = sprite()
        val faded = base.copy(
            frames = base.frames.mapIndexed { index, frame ->
                if (index != 1) {
                    frame
                } else {
                    frame.copy(cels = frame.cels.map { if (it.layerIndex == 2) it.copy(opacity = 100) else it })
                }
            },
        )

        val result = seed(source(faded))

        assertEquals(art(5), result.images[5])
        assertContains(result.report.lines, "  reduced opacity on frame 2: seeded at full opacity")
    }

    @Test
    fun `marker names ignore case and outer spaces, and two of a name are refused`() {
        val base = sprite()
        val renamed = base.copy(layers = base.layers.dropLast(1) + AseLayer("  NEAR "))
        assertEquals(art(4), seed(source(renamed)).images[4])

        val twice = base.copy(layers = base.layers + AseLayer("Near"))
        val error = assertFailsWith<IllegalArgumentException> { source(twice) }
        assertContains(error.message.orEmpty(), "'near'")
    }

    @Test
    fun `a handoff without art or draft is refused by name`() {
        val base = sprite()
        listOf("art", "draft").forEach { name ->
            val renamed = base.copy(layers = base.layers.map { if (it.name == name) it.copy(name = "x") else it })

            val error = assertFailsWith<IllegalArgumentException> { source(renamed) }

            assertContains(error.message.orEmpty(), "'$name'")
        }
    }

    @Test
    fun `an earlier seed is never read`() {
        val base = sprite()
        val old = base.copy(
            layers = base.layers + AseLayer("roto seed"),
            frames = base.frames.map { it.copy(cels = it.cels + AseCel(4, art(0))) },
        )

        assertEquals(seed(source(base)).images, seed(source(old)).images)
    }

    /** The painted [sprite] with a part layer per name, its one cel on the frame and pixel given. */
    private fun withParts(base: AseSprite, vararg parts: Triple<String, Int, IndexedRaster>) = base.copy(
            layers = base.layers + parts.map { AseLayer(it.first) },
            frames = base.frames.mapIndexed { index, frame ->
                val cels = parts.mapIndexedNotNull { i, part ->
                    AseCel(base.layers.size + i, part.third).takeIf { part.second == index }
                }
                frame.copy(cels = frame.cels + cels)
            },
        )

    private val head = raster("..11..", "......", "......", "......")

    @Test
    fun `a part layer alone, without art, is enough to seed`() {
        val base = withParts(sprite(painted = emptyList()), Triple("part head", 0, head))

        val result = seed(source(base), SeedSettings())

        assertEquals(head, result.images[0])
        assertEquals("walk_EAST: 8 of 8 frames seeded: 8 parts", result.report.lines.first())
    }

    @Test
    fun `an applicable half-cycle seed is used alone, and parts fill the frames without a painted partner`() {
        val base = withParts(sprite(painted = listOf(0)), Triple("part head", 0, head))

        val result = seed(source(base))

        assertEquals(art(4), result.images[4])
        assertEquals(head, result.images[1])
        assertEquals("walk_EAST: 7 of 8 frames seeded: 1 half-cycle, 6 parts", result.report.lines.first())
    }

    @Test
    fun `parts are stacked in layer order from bottom to top`() {
        val over = raster("..2...", "......", "......", "......")
        val base = withParts(sprite(painted = emptyList()), Triple("part head", 0, head), Triple("part hat", 0, over))

        val result = seed(source(base), SeedSettings())

        assertEquals(raster("..21..", "......", "......", "......"), result.images[0])
    }

    @Test
    fun `part names ignore case and outer spaces, and two of a name are refused`() {
        val base = sprite()
        val named = source(withParts(base, Triple("  PART Head ", 0, head)))
        assertEquals(listOf("Head"), named.parts.map { it.name })

        val twice = withParts(base, Triple("part head", 0, head), Triple("Part  HEAD", 1, head))
        val error = assertFailsWith<IllegalArgumentException> { source(twice) }
        assertContains(error.message.orEmpty(), "'part head'")
    }

    @Test
    fun `a part at reduced opacity is seeded and reported`() {
        val base = withParts(sprite(painted = emptyList()), Triple("part head", 2, head))
        val faded = base.copy(
            frames = base.frames.map { frame ->
                frame.copy(cels = frame.cels.map { if (it.layerIndex == 4) it.copy(opacity = 100) else it })
            },
        )

        val result = seed(source(faded), SeedSettings())

        assertEquals(head, result.images[2])
        assertContains(result.report.lines, "  reduced opacity on frame 3: seeded at full opacity")
    }

    @Test
    fun `a frame where the part is not found is named with the cost`() {
        val base = withParts(sprite(painted = emptyList()), Triple("part head", 0, head))
        val gone = base.copy(
            frames = base.frames.mapIndexed { index, frame ->
                if (index != 3) frame else frame.copy(cels = frame.cels.filter { it.layerIndex != 1 })
            },
        )

        val result = seed(source(gone), SeedSettings())

        assertNull(result.images[3])
        assertEquals(
            listOf("  frame 4: head not found (cost 100 %)", "  no seed on frame 4"),
            result.report.lines.takeLast(2),
        )
    }

    private val block = IndexedRaster.of(8, 8) { x, y -> if (x in 2..5 && y in 2..5) 1 else 0 }

    private val blockArt = IndexedRaster.of(8, 8) { x, y -> if (block[x, y] != 0) 2 else 0 }

    /** Four frames of one still [block], painted on the first, with [extra] layers holding a cel there. */
    private fun stillSprite(vararg extra: Pair<String, IndexedRaster>, opacity: Int = 255): AseSprite {
        val layers = listOf("draft", "art") + extra.map { it.first }
        val frames = List(4) { index ->
            val marks = if (index != 0) {
                emptyList()
            } else {
                listOf(AseCel(1, blockArt, opacity = opacity)) +
                    extra.mapIndexed { i, layer -> AseCel(2 + i, layer.second) }
            }
            AseFrame(100, listOf(AseCel(0, block)) + marks)
        }
        return AseSprite(8, 8, SeedFixtures.PALETTE, layers.map { AseLayer(it) }, frames)
    }

    @Test
    fun `carry-over fills the frames whose draft did not change, unless it is off`() {
        val result = seed(source(stillSprite()), SeedSettings())

        assertEquals(listOf(null, blockArt, blockArt, blockArt), result.images)
        assertEquals("walk_EAST: 3 of 4 frames seeded: 3 carry-over", result.report.lines.first())
        val off = seed(source(stillSprite()), SeedSettings(carryOver = false))
        assertEquals(List(4) { null }, off.images)
    }

    @Test
    fun `part stamps lie over the carry-over`() {
        val dot = IndexedRaster.of(8, 8) { x, y -> if (x == 2 && y == 2) 3 else 0 }

        val result = seed(source(stillSprite("part dot" to dot)), SeedSettings())

        val expected = IndexedRaster.of(8, 8) { x, y -> if (dot[x, y] != 0) 3 else blockArt[x, y] }
        assertEquals(expected, result.images[1])
        assertEquals("walk_EAST: 3 of 4 frames seeded: 3 parts, 3 carry-over", result.report.lines.first())
    }

    @Test
    fun `carried art at reduced opacity is reported`() {
        val result = seed(source(stillSprite(opacity = 100)), SeedSettings())

        assertContains(result.report.lines, "  reduced opacity on frame 1: seeded at full opacity")
    }

    private fun canvas(label: Int, inside: (x: Int, y: Int) -> Boolean) =
        IndexedRaster.of(16, 16) { x, y -> if (inside(x, y)) label else 0 }

    /** Two frames with the drafts [from] and [to]; the first is painted with [art] and holds [part]. */
    private fun pairSprite(from: IndexedRaster, to: IndexedRaster, art: IndexedRaster, part: IndexedRaster) =
        AseSprite(
            16,
            16,
            SeedFixtures.PALETTE,
            listOf("draft", "art", "part dot").map { AseLayer(it) },
            listOf(
                AseFrame(100, listOf(AseCel(0, from), AseCel(1, art), AseCel(2, part))),
                AseFrame(100, listOf(AseCel(0, to))),
            ),
        )

    @Test
    fun `source pixels under a part are dropped where the part is stamped elsewhere`() {
        // Only the mark beside the part moves, so the stamp moves and the whole figure does not.
        fun draft(mark: Int) = IndexedRaster.of(16, 16) { x, y ->
            when {
                x == mark && y == 6 -> 2
                x in 3..12 && y in 3..12 -> 1
                else -> 0
            }
        }
        val art = canvas(2) { x, y -> x in 3..12 && y in 3..12 }
        val dot = canvas(3) { x, y -> x == 6 && y == 6 }

        val result = seed(source(pairSprite(draft(8), draft(9), art, dot)), SeedSettings())

        val seeded = requireNotNull(result.images[1])
        assertEquals(0, seeded[6, 6])
        assertEquals(3, seeded[7, 6])
        assertEquals(2, seeded[5, 6])
    }

    @Test
    fun `source pixels under a part that is not found are carried`() {
        // All but three rows of the figure go, too much for the part's window to match anywhere.
        val from = canvas(1) { _, y -> y in 3..12 }
        val to = canvas(1) { _, y -> y in 5..7 }
        val line = canvas(3) { x, y -> x in 3..12 && y == 6 }

        val result = seed(source(pairSprite(from, to, canvas(2) { _, y -> y in 3..12 }, line)), SeedSettings())

        assertEquals(canvas(2) { _, y -> y == 6 }, result.images[1])
        assertContains(result.report.lines, "  frame 2: dot not found (cost 40 %)")
    }

    @Test
    fun `a stamp moved off the canvas seeds nothing`() {
        val from = canvas(1) { x, y -> x in 8..14 && y in 2..13 }
        val to = canvas(1) { x, y -> x in 9..15 && y in 2..13 }
        val dot = canvas(3) { x, y -> x == 15 && y == 6 }

        val result = seed(
            source(pairSprite(from, to, canvas(2) { x, y -> x == 8 && y == 2 }, dot)),
            SeedSettings(carryOver = false),
        )

        assertNull(result.images[1])
        assertEquals(listOf("walk_EAST: 0 of 2 frames seeded"), result.report.lines.take(1))
        assertEquals("  no seed on frame 2", result.report.lines.last())
    }
}
