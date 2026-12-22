package com.roto.core.seed

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.ase.AseTag
import com.roto.core.framebox.DepthSettings
import com.roto.core.palette.Palette
import com.roto.core.profile.Clip
import com.roto.core.profile.TimeRange
import com.roto.core.publish.ArtFrames
import com.roto.core.review.ArtLint
import com.roto.core.review.Flipbook
import com.roto.core.review.LintContext
import com.roto.core.seed.SeedFixtures.RAMPS
import com.roto.core.seed.SeedFixtures.SWAP
import com.roto.core.seed.SeedFixtures.art
import com.roto.core.seed.SeedFixtures.seeds
import com.roto.core.seed.SeedFixtures.sprite
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SeedWriterTest {

    private lateinit var tempRoot: Path
    private lateinit var file: Path

    private val clip = Clip("walk", "EAST", "a.mov", TimeRange(0, 10), seed = SWAP)

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-seed")
        file = tempRoot.resolve("walk_EAST.ase")
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    private fun write(sprite: AseSprite) = AseCodec.write(sprite, file)

    private fun seed(clip: Clip = this.clip, beforeCheck: () -> Unit = {}) =
        SeedWriter.write(file, clip, { RAMPS }, beforeCheck = beforeCheck)

    private fun artCels(sprite: AseSprite): List<AseCel?> {
        val layer = sprite.layers.indexOfFirst { it.name == "art" }
        return sprite.frames.map { frame -> frame.cels.firstOrNull { it.layerIndex == layer } }
            .map { it?.copy(layerIndex = 0) }
    }

    @Test
    fun `the seed layer goes locked above draft and every other layer is unchanged`() {
        val base = sprite()
        val original = base.copy(
            layers = base.layers.dropLast(1) + AseLayer("near", visible = false),
            tags = listOf(AseTag("walk", 0, 7)),
        )
        write(original)

        seed()

        val seeded = AseCodec.read(file)
        assertEquals(listOf("reference", "draft", "roto seed", "art", "near"), seeded.layers.map { it.name })
        assertEquals(AseLayer("roto seed", editable = false), seeded.layers[2])
        assertEquals(original.layers, seeded.layers - seeded.layers[2])
        val others = seeded.frames.map { frame ->
            frame.copy(
                cels = frame.cels.filter { it.layerIndex != 2 }
                    .map { it.copy(layerIndex = if (it.layerIndex > 2) it.layerIndex - 1 else it.layerIndex) },
            )
        }
        assertEquals(original.frames, others)
        assertEquals(original.tags, seeded.tags)
        assertEquals(List(4) { null } + (4..7).map { art(it) }, seeds(seeded))
        assertEquals(listOf("walk_EAST.ase"), tempRoot.listDirectoryEntries().map { it.name })
    }

    @Test
    fun `seeding again gives identical bytes and leaves the art as it was`() {
        write(sprite())
        val saved = artCels(AseCodec.read(file))

        seed()
        val first = file.readBytes()
        seed()

        assertContentEquals(first, file.readBytes())
        assertEquals(saved, artCels(AseCodec.read(file)))
    }

    @Test
    fun `a frame painted after a seed loses its seed, and all painted removes the layer`() {
        write(sprite())
        seed()
        paint(4)

        seed()

        assertEquals(null, seeds(AseCodec.read(file))[4])
        assertEquals(art(5), seeds(AseCodec.read(file))[5])

        listOf(5, 6, 7).forEach(::paint)
        val report = seed()

        assertEquals(listOf("walk_EAST: Nothing to seed"), report.lines)
        assertEquals(listOf("reference", "draft", "art", "near"), AseCodec.read(file).layers.map { it.name })
    }

    private fun paint(frame: Int) {
        val sprite = AseCodec.read(file)
        val layer = sprite.layers.indexOfFirst { it.name == "art" }
        val frames = sprite.frames.mapIndexed { index, old ->
            if (index == frame) old.copy(cels = old.cels + AseCel(layer, art(frame))) else old
        }
        write(sprite.copy(frames = frames))
    }

    @Test
    fun `a file with nothing to seed and no seed layer is not written`() {
        write(sprite(painted = (0..7).toList()))
        val before = file.readBytes()
        val stamp = file.getLastModifiedTime()

        seed()

        assertContentEquals(before, file.readBytes())
        assertEquals(stamp, file.getLastModifiedTime())
    }

    @Test
    fun `a file changed during the run is not overwritten`() {
        write(sprite())
        val other = sprite(painted = listOf(0))

        val error = assertFailsWith<SeedException> { seed { write(other) } }

        assertEquals("The handoff changed while seeding; seed again", error.message)
        assertEquals(other, AseCodec.read(file))
        assertEquals(listOf("walk_EAST.ase"), tempRoot.listDirectoryEntries().map { it.name })
    }

    @Test
    fun `an unreadable file is never written`() {
        val damaged = byteArrayOf(1, 2, 3)
        file.writeBytes(damaged)

        assertFailsWith<java.io.IOException> { seed() }

        assertContentEquals(damaged, file.readBytes())
    }

    @Test
    fun `publish, the flipbook and lint give the same result with and without a seed layer`() {
        write(sprite())
        val before = AseCodec.read(file)
        seed()
        val after = AseCodec.read(file)

        assertContentEquals(
            ArtFrames.readPartial(before, "walk_EAST").toTypedArray(),
            ArtFrames.readPartial(after, "walk_EAST").toTypedArray(),
        )
        fun played(sprite: AseSprite) = Flipbook.of(sprite, "walk_EAST", loop = true).frames.map { it.image }
        assertEquals(played(before), played(after))
        fun linted(sprite: AseSprite) = ArtLint.run(
            ArtFrames.readPartial(sprite, "walk_EAST"),
            LintContext(Palette(sprite.palette.drop(1)), RAMPS, outline = false, DepthSettings(), loop = true),
        )
        assertEquals(linted(before).findings, linted(after).findings)
        assertContains(after.layers.map { it.name }, "roto seed")
    }
}
