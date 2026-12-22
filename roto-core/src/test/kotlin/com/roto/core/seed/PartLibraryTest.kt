package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.image.IndexedRaster
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.TimeRange
import com.roto.core.seed.SeedFixtures.PALETTE
import com.roto.core.seed.SeedFixtures.RAMPS
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WIDTH = 12
private const val HEIGHT = 16

/** A 3x3 head of colour 1 over a torso of colour 3, moved by ([dx], [dy]); the drawn part is colour 2. */
private fun figure(dx: Int = 0, dy: Int = 0): IndexedRaster = IndexedRaster.of(WIDTH, HEIGHT) { x, y ->
    when {
        x - dx in 4..6 && y - dy in 5..7 -> 1
        x - dx in 3..7 && y - dy in 8..11 -> 3
        else -> 0
    }
}

private fun head(dx: Int = 0, dy: Int = 0, colour: Int = 2): IndexedRaster =
    IndexedRaster.of(WIDTH, HEIGHT) { x, y -> if (x - dx in 4..6 && y - dy in 5..7) colour else 0 }

private val BLANK = IndexedRaster.of(WIDTH, HEIGHT) { _, _ -> 0 }

/** A handoff with [drafts] and no art; [parts] are layers by name, each with its cel on the first frame. */
private fun handoff(
    drafts: List<IndexedRaster> = listOf(figure()),
    parts: Map<String, IndexedRaster?> = emptyMap(),
    palette: List<Int> = PALETTE,
): AseSprite {
    val layers = (listOf("reference", "draft", "art") + parts.keys).map { AseLayer(it) }
    val frames = drafts.mapIndexed { index, draft ->
        val drawn = parts.values.mapIndexedNotNull { layer, image ->
            image?.takeIf { index == 0 }?.let { AseCel(3 + layer, it) }
        }
        AseFrame(100, listOf(AseCel(1, draft)) + drawn)
    }
    return AseSprite(WIDTH, HEIGHT, palette, layers, frames)
}

class PartLibraryTest {

    private lateinit var tempRoot: Path
    private lateinit var folder: ProfileFolder

    private val walk = Clip("walk", "EAST", "a.mov", TimeRange(0, 10))
    private val run = walk.copy(action = "run")
    private val idle = walk.copy(action = "idle")
    private val west = walk.copy(action = "jump", facing = "WEST")
    private val profile = Profile(clips = listOf(west, walk, run, idle))

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-parts")
        folder = ProfileFolder(tempRoot)
        Files.createDirectories(folder.handoffFile(walk).parent)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    private fun save(clip: Clip, sprite: AseSprite) = AseCodec.write(sprite, folder.handoffFile(clip))

    private fun borrow(target: AseSprite = handoff(), clip: Clip = idle): Borrowed =
        PartLibrary.borrow(target, PartLibrary.lenders(profile, folder, clip))

    @Test
    fun `the lender is the first in profile order with the part, and another facing is ignored`() {
        save(west, handoff(parts = mapOf("part head" to head())))
        save(run, handoff(parts = mapOf("part head" to head(colour = 4))))
        assertEquals(listOf("run_EAST"), borrow().parts.map { it.from })

        save(walk, handoff(parts = mapOf("Part  head " to head())))

        val part = borrow().parts.single()
        assertEquals("head" to "walk_EAST", part.name to part.from)
        assertEquals(head(), part.image)
        assertEquals(figure(), part.draft)
    }

    @Test
    fun `a lender without a cel is passed over, and an empty layer of the target opts out`() {
        save(walk, handoff(parts = mapOf("part head" to null)))
        save(run, handoff(parts = mapOf("part head" to head())))

        assertEquals(listOf("run_EAST"), borrow().parts.map { it.from })
        assertTrue(borrow(handoff(parts = mapOf("part HEAD" to null))).parts.isEmpty())
        assertTrue(borrow().skipped.isEmpty())
    }

    @Test
    fun `an unreadable lender, or one that does not fit the palette, is skipped and named`() {
        folder.handoffFile(walk).writeText("not a sprite")
        save(run, handoff(parts = mapOf("part head" to head())))

        val borrowed = borrow()

        assertEquals(listOf("run_EAST"), borrowed.parts.map { it.from })
        assertEquals(listOf("walk_EAST"), borrowed.skipped.map { it.clip })
        assertContains(borrowed.skipped.single().reason, "cannot be read")

        val lacking = borrow(handoff(palette = PALETTE.take(2) + PALETTE.drop(3)))
        assertTrue(lacking.parts.isEmpty())
        assertContains(lacking.skipped.last().reason, "palette")
    }

    @Test
    fun `a lender with one colour the target lacks gives none of its parts`() {
        save(walk, handoff(parts = mapOf("part head" to head(), "part hand" to head(colour = 4))))

        val borrowed = borrow(handoff(palette = PALETTE.take(2) + PALETTE.drop(3)))

        assertTrue(borrowed.parts.isEmpty())
        assertEquals(listOf("walk_EAST"), borrowed.skipped.map { it.clip })
    }

    @Test
    fun `a lender of another canvas size is skipped and named`() {
        save(walk, handoff(parts = mapOf("part head" to head())).let { it.copy(height = it.height + 1) })

        val borrowed = borrow()

        assertTrue(borrowed.parts.isEmpty())
        assertContains(borrowed.skipped.single().reason, "canvas")
    }

    @Test
    fun `colours are matched by value into the target's palette`() {
        val turned = listOf(PALETTE[0]) + PALETTE.drop(1).reversed()
        save(walk, handoff(parts = mapOf("part head" to head())))

        val part = borrow(handoff(palette = turned)).parts.single()

        assertEquals(head(colour = 3), part.image)
        assertEquals(PALETTE[1], turned[part.draft[4, 5]])
    }

    @Test
    fun `the first search reaches a quarter of the canvas and stays at the start until a match`() {
        val drafts = listOf(BLANK, figure(dx = 4), figure())

        val stamps = PartStamps.placeBorrowed(head(), figure(), drafts, 0)

        assertNull(stamps[0]?.image)
        assertEquals(head(dx = 4), stamps[1]?.image)
        // Later searches reach an eighth of the canvas around the last match only.
        assertTrue(stamps[2]?.image != head())
    }

    @Test
    fun `a borrowed head is placed on a clip with another action and the report names the lender`() {
        save(walk, handoff(parts = mapOf("part head" to head())))
        folder.handoffFile(run).writeText("not a sprite")
        save(idle, handoff(listOf(figure(dx = 3), figure(dx = 3, dy = -1))))

        val report = SeedWriter.write(
            folder.handoffFile(idle),
            idle,
            { RAMPS },
            PartLibrary.lenders(profile, folder, idle),
        )

        assertEquals("idle_EAST: 2 of 2 frames seeded: 2 parts; head from walk_EAST", report.lines.first())
        assertTrue(report.lines.any { it.startsWith("  run_EAST not used for parts: it cannot be read") })
        assertEquals(
            listOf(head(dx = 3), head(dx = 3, dy = -1)),
            SeedFixtures.seeds(AseCodec.read(folder.handoffFile(idle))),
        )
    }

    @Test
    fun `a half-cycle that covers every unpainted frame names no lender`() {
        // Symmetric across the canvas, so the two halves overlap fully.
        val draft = IndexedRaster.of(WIDTH, HEIGHT) { x, y -> if (x in 3..8 && y in 5..11) 3 else 0 }
        val frames = listOf(SeedFrame(head(), draft, null, false), SeedFrame(null, draft, null, false))
        val art = SeedSource(PALETTE, 0, frames, emptyList())
        val settings = SeedSettings(halfCycle = HalfCycle.FLIP)

        val report = Seeder.seed("idle_EAST", art, settings, { RAMPS }, true) { fadedHead() }.report

        assertEquals(listOf("idle_EAST: 1 of 2 frames seeded: 1 half-cycle"), report.lines)
    }

    @Test
    fun `a faded borrowed part that is found on no frame has no opacity note`() {
        val source = SeedSource(PALETTE, 0, listOf(SeedFrame(null, BLANK, null, false)), emptyList())

        val report = Seeder.seed("idle_EAST", source, SeedSettings(), { RAMPS }, true) { fadedHead() }.report

        assertEquals("idle_EAST: 0 of 1 frames seeded; head from walk_EAST", report.lines.first())
        assertTrue(report.lines.none { "opacity" in it })
    }

    private fun fadedHead() =
        Borrowed(listOf(LentPart("head", "walk_EAST", head(), figure(), faded = true)), emptyList())
}
