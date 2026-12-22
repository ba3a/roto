package com.roto.core.render

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseLayer
import com.roto.core.cache.StageCache
import com.roto.core.cycle.CycleAnalyser
import com.roto.core.draft.DraftSettings
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.mask.BrushMode
import com.roto.core.mask.BrushPoint
import com.roto.core.mask.BrushStroke
import com.roto.core.model.ModelClip
import com.roto.core.model.ModelFrame
import com.roto.core.model.ModelRepository
import com.roto.core.palette.ProjectPalette
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.publish.ClipManifestCodec
import com.roto.core.publish.Publisher
import com.roto.core.render.SyntheticWalk.Companion.CLIP
import com.roto.core.render.SyntheticWalk.Companion.PROFILE
import com.roto.core.render.SyntheticWalk.Companion.STILL
import com.roto.core.seed.ClipSeeder
import com.roto.core.seed.HalfCycle
import com.roto.core.seed.SeedSettings
import com.roto.core.video.FrameRate
import com.roto.core.zone.ZoneSettings
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ProfileRendererTest {

    private lateinit var tempRoot: Path
    private lateinit var walk: SyntheticWalk

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-render")
        walk = SyntheticWalk(tempRoot)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `every clip's handoff is written, one frame per key frame`() {
        val report = renderer().render(PROFILE, walk.folder)

        assertEquals(listOf(walk.folder.handoffFile(CLIP)), report.files)
        val sprite = AseCodec.read(walk.folder.handoffFile(CLIP))
        assertEquals(SyntheticWalk.KEY_FRAMES, sprite.frames.size)
        assertEquals(
            listOf(HandoffMerge.REFERENCE, HandoffMerge.DRAFT, HandoffMerge.ART),
            sprite.layers.map { it.name },
        )
    }

    @Test
    fun `a render from a warm cache extracts no frames again`() {
        renderer().render(PROFILE, walk.folder)
        renderer().render(PROFILE, walk.folder)

        assertEquals(1, walk.extractions())
    }

    @Test
    fun `re-rendering with new draft settings keeps the art`() {
        renderer().render(PROFILE, walk.folder)
        walk.trace(CLIP)
        val art = artCels()

        val undithered = CLIP.copy(draft = DraftSettings(dither = false))
        renderer().render(PROFILE.copy(clips = listOf(undithered)), walk.folder)

        assertEquals(art, artCels())
    }

    @Test
    fun `each written clip is reported with the count done and the total`() {
        val told = mutableListOf<Pair<Int, Int>>()

        renderer().render(PROFILE, walk.folder) { told += it.done to it.total }

        assertEquals(listOf(1 to 1), told)
    }

    @Test
    fun `a clip that fails is not reported`() {
        val told = mutableListOf<Pair<Int, Int>>()

        assertFailsWith<RenderException> {
            renderer().render(PROFILE.copy(scale = null), walk.folder) { told += it.done to it.total }
        }

        assertEquals(emptyList(), told)
    }

    @Test
    fun `a profile without clips has nothing to render`() {
        val failure = assertFailsWith<RenderException> { renderer().render(Profile(), walk.folder) }

        assertContains(failure.message!!, "nothing to render")
    }

    @Test
    fun `an unmarked scale stops the render, naming the clip`() {
        val failure = assertFailsWith<RenderException> { renderer().render(PROFILE.copy(scale = null), walk.folder) }

        assertContains(failure.message!!, CLIP.id)
        assertContains(failure.message!!, "scale")
    }

    @Test
    fun `a clip with no zones sampled stops the render, naming the clip`() {
        val unzoned = PROFILE.copy(clips = listOf(CLIP.copy(zoning = ZoneSettings())))

        val failure = assertFailsWith<RenderException> { renderer().render(unzoned, walk.folder) }

        assertContains(failure.message!!, CLIP.id)
        assertContains(failure.message!!, "zones")
    }

    @Test
    fun `masking needs neither a palette nor a scale nor zones, and comes at the probed frame rate`() {
        val clip = CLIP.copy(zoning = ZoneSettings())
        val footage = footage(clip)

        val masks = ClipMasking(footage, cache(), clip).masks.get()

        assertEquals(SyntheticWalk.FRAMES, masks.size)
        assertTrue(masks.all { it.count() > 0 })
        assertEquals(FrameRate(30, 1), footage.frameRate)
    }

    @Test
    fun `every masking of a clip shares one copy of its frames`() {
        val footage = footage(CLIP)
        val frames = footage.frames.get()

        ClipMasking(footage, cache(), CLIP).masks.get()
        ClipMasking(footage, cache(), CLIP.copy(mask = CLIP.mask.copy(openRadius = 0))).masks.get()

        assertSame(frames, footage.frames.get())
        assertEquals(1, walk.extractions())
    }

    @Test
    fun `a brush fix reaches the draft and moves neither the key frames nor the crop`() {
        val plain = pipeline(CLIP.copy(fixes = emptyList()))
        val keyFrame = plain.masking.keyFrames.frames[1]
        // The walker's centre is 20 + 2 * frame: this paints just beside it, inside the canvas crop.
        val beside = BrushPoint(20 + 2 * keyFrame + 12, 30)
        val fixes = listOf(BrushStroke(keyFrame, BrushMode.ADD, radius = 3, points = listOf(beside)))
        val fixed = pipeline(CLIP.copy(fixes = fixes))

        assertEquals(plain.masking.keyFrames, fixed.masking.keyFrames)
        assertEquals(plain.boxes.key, fixed.boxes.key)
        assertNotEquals(plain.drafts.get()[1], fixed.drafts.get()[1])
        assertEquals(plain.drafts.get()[0], fixed.drafts.get()[0])
    }

    @Test
    fun `markers set the handoff's key frames and durations, and the cycle stage is not run`() {
        val marked = CLIP.copy(markers = listOf(2, 5, 9), fixes = emptyList())

        renderer().render(PROFILE.copy(clips = listOf(marked)), walk.folder)

        val sprite = AseCodec.read(walk.folder.handoffFile(marked))
        assertEquals(listOf(100, 134), sprite.frames.map { it.durationMs })
        assertFalse(walk.folder.cacheFolder.resolve(CycleAnalyser.STAGE).exists())
    }

    @Test
    fun `a mask fix beyond the clip stops the render, naming the clip`() {
        val stroke = BrushStroke(99, BrushMode.ADD, radius = 1, points = listOf(BrushPoint(1, 1)))
        val beyond = PROFILE.copy(clips = listOf(CLIP.copy(fixes = listOf(stroke))))

        val failure = assertFailsWith<RenderException> { renderer().render(beyond, walk.folder) }

        assertContains(failure.message!!, CLIP.id)
        assertContains(failure.message!!, "frame 99")
    }

    @Test
    fun `a still goes through the same stages to one key frame shown for a second, and probes nothing`() {
        walk.useStill()
        val profile = walk.repository.load(SyntheticWalk.PROFILE_ID)

        renderer().render(profile, walk.folder)

        val sprite = AseCodec.read(walk.folder.handoffFile(STILL))
        assertEquals(listOf(1_000), sprite.frames.map { it.durationMs })
        assertEquals(
            listOf(HandoffMerge.REFERENCE, HandoffMerge.DRAFT, HandoffMerge.ART),
            sprite.layers.map { it.name },
        )
        assertFalse(walk.runner.commands.any { it.first() == "ffprobe" })
        assertEquals(0, walk.extractions())
    }

    @Test
    fun `a still publishes as a one-frame clip that does not loop`() {
        walk.useStill()
        val profile = walk.repository.load(SyntheticWalk.PROFILE_ID)
        renderer().render(profile, walk.folder)
        walk.trace(STILL)

        Publisher(walk.project, walk.repository, walk.runner).publish(SyntheticWalk.PROFILE_ID, profile, walk.folder)

        val frame = walk.project.frameFile(SyntheticWalk.PROFILE_ID, STILL.action, STILL.facing, 0)
        assertTrue(PngCodec.read(frame).toArgbArray().any { Argb.alpha(it) != 0 })
        val manifestFile = walk.project.manifestFile(SyntheticWalk.PROFILE_ID, STILL.action, STILL.facing)
        val manifest = ClipManifestCodec.read(manifestFile)
        assertEquals(1, manifest.frames.size)
        assertFalse(manifest.loop)
    }

    @Test
    fun `a wall photo with nobody missing from it stops the render, naming the clip`() {
        val noFigure = Clip.still("idle", "EAST", "wall.png", "wall.png")
        val profile = PROFILE.copy(clips = listOf(noFigure.copy(zoning = STILL.zoning)))

        val failure = assertFailsWith<RenderException> { renderer().render(profile, walk.folder) }

        assertContains(failure.message!!, noFigure.id)
        assertContains(failure.message!!, "figure")
    }

    @Test
    fun `a chosen model is written as the model layer`() {
        saveModel()

        renderer().render(PROFILE.copy(clips = listOf(CLIP.copy(model = MODEL_KEY))), walk.folder)

        val sprite = AseCodec.read(walk.folder.handoffFile(CLIP))
        assertEquals(
            listOf(HandoffMerge.MODEL, HandoffMerge.REFERENCE, HandoffMerge.DRAFT, HandoffMerge.ART),
            sprite.layers.map { it.name },
        )
    }

    @Test
    fun `a missing model stops the render, naming the clip and the model`() {
        val failure = assertFailsWith<RenderException> {
            renderer().render(PROFILE.copy(clips = listOf(CLIP.copy(model = MODEL_KEY))), walk.folder)
        }

        assertContains(failure.message!!, CLIP.id)
        assertContains(failure.message!!, MODEL_KEY)
    }

    private fun saveModel() {
        val canvas = walk.project.config.canvas
        val raster = Raster.of(canvas.width, canvas.height) { _, _ -> Argb.of(200, 30, 30) }
        val frames = listOf(ModelFrame(raster, 100), ModelFrame(raster, 100))
        ModelRepository(walk.folder).save(ModelClip("walk", "EAST", frames, true, "test"))
    }

    /** Adds a seed layer in a colour the palette lacks, which the next render has to remove. */
    private fun addLostSeed() {
        val handoff = walk.folder.handoffFile(CLIP)
        val sprite = AseCodec.read(handoff)
        val alien = Argb.of(1, 2, 3)
        val seeded = sprite.copy(
            palette = sprite.palette + alien,
            layers = sprite.layers + AseLayer(HandoffMerge.SEED, editable = false),
            frames = sprite.frames.map { frame ->
                val image = IndexedRaster.of(sprite.width, sprite.height) { _, _ -> sprite.palette.size }
                frame.copy(cels = frame.cels + AseCel(sprite.layers.size, image))
            },
        )
        AseCodec.write(seeded, handoff)
    }

    private fun cache() = StageCache(walk.folder.cacheFolder)

    private fun footage(clip: Clip) = ClipFootage(walk.ffmpeg, cache(), walk.folder, clip)

    private fun pipeline(clip: Clip): ClipPipeline {
        val drawing = Drawing(walk.project.config.canvas, ProjectPalette.load(walk.project), PROFILE.scale)
        return ClipPipeline(ClipMasking(footage(clip), cache(), clip), cache(), drawing)
    }

    private fun renderer() = ProfileRenderer(walk.project, walk.ffmpeg)

    private fun artCels() = AseCodec.read(walk.folder.handoffFile(CLIP)).let { sprite ->
        val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
        sprite.frames.map { frame -> frame.cels.filter { it.layerIndex == art } }
    }

    @Test
    fun `seeds and renders leave the art as it was saved, and a lost seed colour is noted by clip`() {
        renderer().render(PROFILE, walk.folder)
        val handoff = walk.folder.handoffFile(CLIP)
        val sprite = AseCodec.read(handoff)
        val draft = sprite.layers.indexOfFirst { it.name == HandoffMerge.DRAFT }
        val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
        val frames = sprite.frames.mapIndexed { index, frame ->
            if (index >= sprite.frames.size / 2) return@mapIndexed frame
            frame.copy(cels = frame.cels + frame.cels.single { it.layerIndex == draft }.copy(layerIndex = art))
        }
        AseCodec.write(sprite.copy(frames = frames), handoff)
        // The seed layer goes below art, so only the layer's index may change.
        fun artPixels() = artCels().map { cels -> cels.map { it.copy(layerIndex = 0) } }
        val saved = artPixels()
        val seeding = CLIP.copy(loop = true, seed = SeedSettings(HalfCycle.FLIP))
        val profile = PROFILE.copy(clips = listOf(seeding))

        repeat(2) {
            val seeded = ClipSeeder(walk.project).seed(profile, walk.folder, seeding)
            val report = renderer().render(profile, walk.folder)

            assertTrue(seeded.halfCycle.isNotEmpty())
            assertTrue(AseCodec.read(handoff).layers.any { it.name == HandoffMerge.SEED })

            assertEquals(emptyList(), report.notes)
            assertEquals(saved, artPixels())
        }
    }

    @Test
    fun `a render notes a seed it had to remove`() {
        renderer().render(PROFILE, walk.folder)
        addLostSeed()

        val report = renderer().render(PROFILE, walk.folder)

        assertContains(report.notes.single(), "${CLIP.id}: the seed layer was removed")
        assertFalse(AseCodec.read(walk.folder.handoffFile(CLIP)).layers.any { it.name == HandoffMerge.SEED })
    }

    @Test
    fun `a written clip's note is told before a later clip fails`() {
        renderer().render(PROFILE, walk.folder)
        addLostSeed()
        val failing = CLIP.copy(facing = "WEST", model = MODEL_KEY)
        val told = mutableListOf<String>()

        assertFailsWith<RenderException> {
            renderer().render(PROFILE, walk.folder, listOf(CLIP, failing)) { told += it.notes }
        }

        assertContains(told.single(), "${CLIP.id}: the seed layer was removed")
    }

    private companion object {
        const val MODEL_KEY = "walk_EAST"
    }
}
