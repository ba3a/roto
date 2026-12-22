package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseLayer
import com.roto.core.seed.SeedFixtures.FLIP
import com.roto.core.seed.SeedFixtures.RAMPS
import com.roto.core.seed.SeedFixtures.SWAP
import com.roto.core.seed.SeedFixtures.art
import com.roto.core.seed.SeedFixtures.sprite
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SeederTest {

    private fun seed(source: SeedSource, settings: SeedSettings = SWAP, loop: Boolean = true) =
        Seeder.seed("walk_EAST", source, settings, { RAMPS }, loop)

    private fun source(sprite: com.roto.core.ase.AseSprite) = SeedSource.read(sprite, "walk_EAST")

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
}
