package com.roto.app

import com.roto.app.ClipBench.Companion.CLIP
import com.roto.app.ClipBench.Companion.result
import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseLayer
import com.roto.core.framebox.ScaleMarks
import com.roto.core.framebox.ScaleSettings
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.image.Raster
import com.roto.core.model.ModelClip
import com.roto.core.model.ModelFrame
import com.roto.core.model.ModelRepository
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.project.OutputFormat
import com.roto.core.project.Project
import com.roto.core.publish.ArtProgress
import com.roto.core.publish.FramePick
import com.roto.core.publish.Mirror
import com.roto.core.publish.Retime
import com.roto.core.seed.HalfCycle
import com.roto.core.seed.LimbPair
import com.roto.core.seed.SeedSettings
import com.roto.core.template.PathTemplate
import com.roto.core.video.Ffmpeg
import com.roto.core.zone.Zone
import com.roto.core.zone.ZoneSample
import com.roto.core.zone.ZoneSettings
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class HandoffModelTest {

    private lateinit var tempRoot: Path
    private lateinit var bench: ClipBench
    private lateinit var panel: HandoffModel

    private val zoned = CLIP.copy(zoning = ZoneSettings(listOf(Zone("body", "skin", listOf(ZoneSample(0, 14, 20))))))
    private val filmedWest = zoned.copy(facing = "WEST")
    private val scale = ScaleSettings(bodyHeight = 30, marks = ScaleMarks(CLIP.id, 0, headTopY = 10, feetY = 39))

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-handoff")
        bench = ClipBench(tempRoot)
        open(Profile(listOf("skin"), scale, listOf(zoned)))
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `seeding waits for a handoff and for painted art`() {
        assertEquals("Render the clip first", panel.state.clips.single().notSeedable)

        render()
        assertEquals("Paint a frame or a part first", panel.state.clips.single().notSeedable)

        drawPart()
        refresh()
        assertNull(panel.state.clips.single().notSeedable)

        paint(zoned, frames = 1)
        refresh()
        assertNull(panel.state.clips.single().notSeedable)

        bench.repository.folder("hero").handoffFile(zoned).writeBytes(byteArrayOf(1, 2, 3))
        refresh()
        val row = panel.state.clips.single()
        assertEquals(assertIs<ArtProgress.Unreadable>(row.art).reason, row.notSeedable)
    }

    @Test
    fun `a part drawn on another clip of the facing is enough to seed a clip with no art`() {
        val run = zoned.copy(action = "run")
        open(Profile(listOf("skin"), scale, listOf(zoned, run)))
        render()
        drawPart()
        refresh()

        assertNull(panel.state.clips.single { it.clip.id == run.id }.notSeedable)
    }

    @Test
    fun `a seed shows its report beside the clip until the next render`() {
        render()
        paint(zoned, frames = 1)

        seed()

        val outcome = assertNotNull(panel.state.seeded)
        assertEquals(zoned.id, outcome.clipId)
        assertFalse(outcome.failed)
        assertContains(outcome.text, "walk_EAST: 7 of 8 frames seeded: 7 carry-over")
        assertContains(outcome.text, "half-cycle skipped: it is off for this clip")
        assertNull(panel.state.running)

        render()
        assertNull(panel.state.seeded)
    }

    @Test
    fun `a seed that cannot be made says why beside the clip`() {
        seed()

        val outcome = assertNotNull(panel.state.seeded)
        assertTrue(outcome.failed)
        assertContains(outcome.text, "Render the clip first")
        assertNull(panel.state.running)
    }

    @Test
    fun `the half-cycle choice and ramp pairs are saved in the profile and read back`() {
        val pair = LimbPair("skin", "suit")

        runBlocking { panel.chooseHalfCycle(zoned, HalfCycleChoice.SWAP) }
        runBlocking { panel.addPair(zoned, pair.near, pair.far) }

        assertEquals(SeedSettings(HalfCycle.SWAP, listOf(pair)), bench.storedClip().seed)
        assertEquals(bench.storedClip().seed, panel.state.clips.single().clip.seed)

        runBlocking { panel.removePair(zoned, 0) }
        assertEquals(SeedSettings(HalfCycle.SWAP), bench.storedClip().seed)
    }

    @Test
    fun `choosing Off or Flip keeps the ramp pairs for the next Swap`() {
        val pairs = listOf(LimbPair("skin", "suit"))
        runBlocking { panel.chooseHalfCycle(zoned, HalfCycleChoice.SWAP) }
        runBlocking { panel.addPair(zoned, "skin", "suit") }

        listOf(HalfCycleChoice.OFF, HalfCycleChoice.FLIP, HalfCycleChoice.SWAP).forEach { choice ->
            runBlocking { panel.chooseHalfCycle(zoned, choice) }

            assertEquals(SeedSettings(choice.way, pairs), bench.storedClip().seed)
        }
    }

    @Test
    fun `a ramp pair needs two different ramps`() {
        assertEquals("Choose two different ramps", pairBlocked("skin", "skin", emptyList()))
        assertEquals("The project has no ramps", pairBlocked("", "", emptyList()))
        assertNull(pairBlocked("skin", "suit", emptyList()))
        assertNull(pairBlocked("suit", "skin", listOf(LimbPair("skin", "suit"))))
        assertEquals("The pair is already added", pairBlocked("skin", "suit", listOf(LimbPair("skin", "suit"))))
    }

    @Test
    fun `the two ramp choices start on different ramps, and on the only one a project has`() {
        assertEquals("skin" to "suit", firstPair(listOf("skin", "suit", "hair")))
        assertEquals("skin" to "skin", firstPair(listOf("skin")))
        assertEquals("" to "", firstPair(emptyList()))
    }

    @Test
    fun `a pair already in the swap is not added again`() {
        runBlocking { panel.chooseHalfCycle(zoned, HalfCycleChoice.SWAP) }
        repeat(2) { runBlocking { panel.addPair(zoned, "skin", "suit") } }

        assertEquals(listOf(LimbPair("skin", "suit")), bench.storedClip().seed.pairs)
    }

    @Test
    fun `turning carry over off is saved in the profile`() {
        runBlocking { panel.setCarryOver(zoned, false) }

        assertEquals(SeedSettings(carryOver = false), bench.storedClip().seed)
        assertEquals(bench.storedClip().seed, panel.state.clips.single().clip.seed)
    }

    private fun seed() = runBlocking { panel.seed(zoned) }

    /** Adds a part layer with one pixel to the rendered handoff. */
    private fun drawPart() {
        val file = bench.repository.folder("hero").handoffFile(zoned)
        val sprite = AseCodec.read(file)
        val pixel = AseCel(sprite.layers.size, IndexedRaster.of(1, 1) { _, _ -> 1 })
        val first = sprite.frames.first().let { it.copy(cels = it.cels + pixel) }
        val frames = listOf(first) + sprite.frames.drop(1)
        AseCodec.write(sprite.copy(layers = sprite.layers + AseLayer("part head"), frames = frames), file)
    }

    @Test
    fun `a clip starts unrendered, with nothing to publish`() {
        val row = panel.state.clips.single()

        assertEquals(ArtProgress.NoHandoff, row.art)
        assertEquals("WEST", row.mirrorsInto)
        assertEquals(emptyList(), panel.state.finished)
    }

    @Test
    fun `a disabled control names its reason`() {
        val row = panel.state.clips.single()
        assertEquals("Render the clip first", row.notRendered)
        assertEquals("Paint every frame of a clip first", panel.state.publishBlocked)
        assertNull(panel.state.busy)

        val running = panel.state.copy(running = "Rendering 1 of 1")
        assertEquals("Wait for the running job to finish", running.busy)
        assertEquals("Wait for the running job to finish", running.publishBlocked)
        assertNull(row.copy(art = ArtProgress.Painted(1, 2)).notRendered)
    }

    @Test
    fun `a render writes the handoff, and what is painted shows on the next read`() {
        render()

        assertEquals("Rendered 1 clip.", panel.state.report)
        val frames = assertIs<ArtProgress.Painted>(art()).total
        assertEquals(ArtProgress.Painted(0, frames), art())

        paint(zoned, frames = 1)
        refresh()
        assertEquals(ArtProgress.Painted(1, frames), art())
        assertEquals(emptyList(), panel.state.finished)

        paint(zoned)
        refresh()
        assertEquals(ArtProgress.Painted(frames, frames), art())
        assertEquals(listOf(zoned), panel.state.finished)
    }

    @Test
    fun `a retime shows its frame count and duration, and is saved to the profile`() {
        render()
        paint(zoned)
        refresh()
        watch(zoned)
        val section = assertNotNull(panel.retiming)
        val total = section.totalFrames
        val painted = assertIs<FlipbookLoad.Ready>(assertNotNull(panel.flipbook).load).flipbook.durations
        assertEquals(total, section.frameCount)
        assertEquals(painted.sumOf { it.toLong() }, section.totalMs)

        section.setSpeed(200)
        section.useFrames(3)

        val keep = FramePick.spread(total, 3)
        assertEquals(3, section.frameCount)
        assertEquals(keep.sumOf { Retime(200).duration(painted[it]).toLong() }, section.totalMs)
        assertTrue(section.changed)
        assertEquals(zoned.retime, bench.storedClip().retime)

        runBlocking { panel.saveRetime() }

        assertEquals(Retime(200, keep), bench.storedClip().retime)
        assertEquals(Retime(200, keep), panel.state.clips.single().clip.retime)
        assertFalse(section.changed)

        section.reset()
        assertEquals(total, section.frameCount)
        assertEquals(painted.sumOf { it.toLong() }, section.totalMs)
    }

    @Test
    fun `rendering again keeps what is painted`() {
        render()
        paint(zoned)

        render()

        assertTrue(art().finished)
    }

    @Test
    fun `a render reports a seed layer it had to remove`() {
        render()
        addLostSeed()

        render()

        assertContains(assertNotNull(panel.state.report), "walk_EAST: the seed layer was removed")
    }

    @Test
    fun `a failed render still reports an earlier clip's removed seed layer`() {
        render()
        addLostSeed()
        val missingModel = zoned.copy(facing = "WEST", model = "walk_WEST")

        runBlocking { panel.render(listOf(zoned, missingModel)) }

        assertContains(assertNotNull(panel.state.message), "walk_WEST")
        assertContains(assertNotNull(panel.state.report), "walk_EAST: the seed layer was removed")
    }

    @Test
    fun `render progress counts clips and shows the time left from three`() {
        val clock = TestTimeSource()
        val project = checkNotNull(bench.home.state.project)
        val timed = HandoffModel(
            ClipTarget(Ffmpeg(bench.runner), bench.repository, "hero"),
            project,
            Editor { },
            bench.runner,
            bench.home,
            clock,
        )

        timed.clipRendered(1, 8)
        assertEquals("Rendering 1 of 8", timed.state.progress)

        clock += 60.seconds
        timed.clipRendered(3, 8)
        assertEquals("Rendering 3 of 8, ~1:40 left", timed.state.progress)
    }

    @Test
    fun `show in folder opens the published folder, and a later run clears it`() {
        val opened = mutableListOf<Path>()
        val project = checkNotNull(bench.home.state.project)
        val opener = HandoffModel(
            ClipTarget(Ffmpeg(bench.runner), bench.repository, "hero"),
            project,
            Editor { },
            bench.runner,
            bench.home,
            folderOpener = { opened.add(it) },
        )
        runBlocking { opener.refresh() }
        runBlocking { opener.showPublished() }
        assertEquals(emptyList(), opened)
        runBlocking { opener.render() }
        paint(zoned)
        runBlocking { opener.refresh() }
        runBlocking { opener.publish() }
        val folder = checkNotNull(opener.state.publishedFolder)
        runBlocking { opener.showPublished() }
        assertEquals(listOf(folder), opened)

        runBlocking { opener.render() }
        assertNull(opener.state.publishedFolder)
    }

    @Test
    fun `file counts are singular for one`() {
        assertEquals("1 file", fileCount(1))
        assertEquals("24 files", fileCount(24))
    }

    @Test
    fun `progress is cleared once a render ends`() {
        render()

        assertNull(panel.state.progress)
    }

    @Test
    fun `a render that cannot run says why, and the panel stays usable`() {
        open(Profile(listOf("skin"), scale = null, listOf(zoned)))

        render()

        assertContains(panel.state.message!!, "scale is not marked")
        assertNull(panel.state.running)
        assertNull(panel.state.report)
    }

    @Test
    fun `a publish takes the finished clips and runs afterPublish`() {
        open(Profile(listOf("skin"), scale, listOf(zoned, filmedWest)))
        runBlocking { panel.render(listOf(zoned)) }
        paint(zoned)
        refresh()

        runBlocking { panel.publish() }

        assertEquals("Published 9 files, and afterPublish ran.", panel.state.report)
        assertTrue(checkNotNull(panel.state.publishedFolder).startsWith(bench.game.toAbsolutePath().normalize()))
        assertTrue(Files.isRegularFile(bench.game.resolve("art/hero/walk_east/000.png")))
        assertFalse(Files.exists(bench.game.resolve("art/hero/walk_west")))
        assertEquals(listOf("sync", "hero"), bench.commands.single())
    }

    @Test
    fun `a publish names the finished clips a shared sheet lacks`() {
        render()
        paint(zoned)
        bench.repository.create("villain")
        bench.repository.save("villain", Profile(listOf("skin"), scale, listOf(zoned)))
        val villain = bench.repository.folder("villain").handoffFile(zoned)
        Files.copy(bench.repository.folder("hero").handoffFile(zoned), villain)
        val project = checkNotNull(bench.home.state.project)
        val sheets = Project(
            project.root,
            project.config.copy(formats = listOf(OutputFormat.Sheet(PathTemplate("art/atlas")))),
        )
        val publishing = HandoffModel(
            ClipTarget(Ffmpeg(bench.runner), bench.repository, "hero"),
            sheets,
            Editor { },
            bench.runner,
            bench.home,
        )
        runBlocking { publishing.refresh() }

        runBlocking { publishing.publish() }

        assertEquals(
            "Published 11 files, and afterPublish ran. " +
                "Finished but never published, so not in the engine files: villain/walk_EAST.",
            publishing.state.report,
        )
    }

    @Test
    fun `a failing afterPublish stays on the panel`() {
        bench.program = { result("", code = 1) }
        render()
        paint(zoned)
        refresh()

        runBlocking { panel.publish() }

        assertContains(panel.state.message!!, "afterPublish failed")
        assertNull(panel.state.report)
    }

    @Test
    fun `a clip may be opted in to mirroring only while its pair is not filmed`() {
        assertEquals("WEST", panel.state.clips.single().mirrorsInto)

        runBlocking { panel.setMirror(zoned, true) }
        assertTrue(bench.storedClip().mirror)
        assertTrue(panel.state.clips.single().clip.mirror)

        render()
        paint(zoned)
        refresh()
        runBlocking { panel.publish() }
        assertTrue(Files.isRegularFile(bench.game.resolve("art/hero/walk_west/000.png")))

        open(Profile(listOf("skin"), scale, listOf(zoned, filmedWest)))
        assertNull(panel.state.clips.first().mirrorsInto)
    }

    @Test
    fun `a handoff opens in the system's editor until one is chosen, and is read again afterwards`() {
        render()
        val handoff = bench.repository.folder("hero").handoffFile(zoned)
        val opened = mutableListOf<Path>()
        bench.systemEditor = Editor { file ->
            opened.add(file)
            paint(zoned)
        }

        runBlocking { panel.paint(zoned) }

        assertEquals(listOf(handoff), opened)
        assertTrue(art().finished)
    }

    @Test
    fun `a chosen editor is run with the handoff`() {
        val program = tempRoot.resolve("libresprite").toAbsolutePath()
        bench.home.chooseEditor(program)
        open(Profile(listOf("skin"), scale, listOf(zoned)))
        render()

        runBlocking { panel.paint(zoned) }

        val handoff = bench.repository.folder("hero").handoffFile(zoned)
        assertEquals(listOf(program.toString(), handoff.toString()), bench.commands.single())
    }

    @Test
    fun `an editor that fails says so`() {
        render()
        bench.systemEditor = Editor { throw IOException("No program for this") }
        runBlocking { panel.paint(zoned) }
        assertEquals("No program for this", panel.state.message)

        bench.home.chooseEditor(tempRoot.resolve("libresprite").toAbsolutePath())
        bench.program = { result("", code = 3) }
        open(Profile(listOf("skin"), scale, listOf(zoned)))
        runBlocking { panel.paint(zoned) }
        assertContains(panel.state.message!!, "exit code 3")
    }

    @Test
    fun `a handoff that cannot be read is named and left out of a publish`() {
        render()
        bench.repository.folder("hero").handoffFile(zoned).writeBytes(byteArrayOf(1, 2, 3))

        refresh()

        assertIs<ArtProgress.Unreadable>(art())
        assertEquals(emptyList(), panel.state.finished)
    }

    @Test
    fun `a damaged profile stays on the panel as a message`() {
        bench.repository.folder("hero").profileFile.writeText("{")

        refresh()

        assertContains(panel.state.message!!, "profile.json")
    }

    @Test
    fun `watching a clip plays its handoff with the project's ramp colours`() {
        render()

        watch(zoned)

        assertEquals(zoned, panel.watched)
        assertIs<FlipbookLoad.Ready>(panel.flipbook!!.load)
        assertTrue(panel.rampColours.isNotEmpty())
        assertFalse(panel.flipbook!!.hasModel)
    }

    @Test
    fun `a mirrored watch plays flipped frames in the same player`() {
        render()
        watch(zoned)
        val player = panel.flipbook!!
        val plain = (player.load as FlipbookLoad.Ready).flipbook.frames.first().image

        watch(zoned, mirrored = true)

        assertSame(player, panel.flipbook)
        assertTrue(panel.watchedMirrored)
        val flipped = (player.load as FlipbookLoad.Ready).flipbook.frames.first().image
        assertEquals(Mirror.flip(plain), flipped)
    }

    @Test
    fun `a clip with a model has a ghost, one without has none`() {
        render()
        val frames = List(2) { ModelFrame(Raster.of(2, 2) { _, _ -> 0 }, 100) }
        val model = ModelClip(CLIP.action, "right", frames, true, "test")
        ModelRepository(bench.repository.folder("hero")).save(model)

        watch(zoned.copy(model = model.key))
        assertTrue(panel.flipbook!!.hasModel)

        panel.stopWatching()
        watch(zoned)
        assertFalse(panel.flipbook!!.hasModel)
    }

    @Test
    fun `a model that cannot be read leaves the ghost off`() {
        render()

        watch(zoned.copy(model = "missing_key"))

        assertFalse(panel.flipbook!!.hasModel)
        assertIs<FlipbookLoad.Ready>(panel.flipbook!!.load)
    }

    @Test
    fun `stop watching clears the player`() {
        render()
        watch(zoned)

        panel.stopWatching()

        assertNull(panel.watched)
        assertNull(panel.flipbook)
    }

    @Test
    fun `an unreadable handoff turns the player off`() {
        watch(zoned)

        assertIs<FlipbookLoad.Disabled>(panel.flipbook!!.load)
    }

    @Test
    fun `a speed that is not whole is asked for, prefilled with the rounded value`() {
        render()
        retimeHandoff(33)

        openGodot()

        assertEquals(30, panel.state.clips.single().godotSpeed)
    }

    @Test
    fun `no speed is asked for without godot frames, without a handoff or when it is whole`() {
        openGodot()
        assertNull(panel.state.clips.single().godotSpeed)

        render()
        retimeHandoff(100)
        refresh()
        assertNull(panel.state.clips.single().godotSpeed)

        retimeHandoff(33)
        open(Profile(listOf("skin"), scale, listOf(zoned)))
        assertNull(panel.state.clips.single().godotSpeed)
    }

    @Test
    fun `a saved speed is stored in the profile, shown again and kept by a later retime`() {
        render()
        retimeHandoff(33)
        openGodot()
        watch(zoned)

        saveSpeed("24")

        assertEquals(24, bench.storedClip().godotSpeed)
        assertEquals(24, panel.state.clips.single().godotSpeed)
        openGodot()
        assertEquals(24, panel.state.clips.single().godotSpeed)

        watch(zoned)
        saveSpeed("25")
        assertNotNull(panel.retiming).setSpeed(150)
        runBlocking { panel.saveRetime() }
        assertEquals(25, bench.storedClip().godotSpeed)
        assertEquals(Retime(150), bench.storedClip().retime)
    }

    @Test
    fun `a speed below 1 or not a number is refused and not saved`() {
        render()
        retimeHandoff(33)
        openGodot()

        listOf("0", "fast").forEach { text ->
            saveSpeed(text)

            val refused = assertNotNull(panel.state.refusedSpeed)
            assertEquals(zoned.id, refused.clipId)
            assertContains(refused.message, "at least 1")
            assertNull(bench.storedClip().godotSpeed)
        }

        saveSpeed("12")
        assertNull(panel.state.refusedSpeed)
        assertEquals(12, bench.storedClip().godotSpeed)
    }

    private fun saveSpeed(text: String) = runBlocking { panel.saveGodotSpeed(panel.state.clips.single().clip, text) }

    /** A panel on the same profile, for a project that also writes Godot frames. */
    private fun openGodot() {
        val project = checkNotNull(bench.home.state.project)
        val formats = listOf(OutputFormat.GodotFrames(PathTemplate("art/{profile}/{profile}")))
        panel = HandoffModel(
            ClipTarget(Ffmpeg(bench.runner), bench.repository, "hero"),
            Project(project.root, project.config.copy(formats = formats)),
            Editor { },
            bench.runner,
            bench.home,
        )
        refresh()
    }

    /** Gives every frame of the handoff the duration [durationMs]. */
    private fun retimeHandoff(durationMs: Int) {
        val handoff = bench.repository.folder("hero").handoffFile(zoned)
        val sprite = AseCodec.read(handoff)
        AseCodec.write(sprite.copy(frames = sprite.frames.map { it.copy(durationMs = durationMs) }), handoff)
    }

    private fun watch(clip: Clip, mirrored: Boolean = false) = runBlocking { panel.watch(clip, mirrored) }

    private fun open(profile: Profile) {
        bench.save(profile)
        bench.home.handOff()
        panel = assertNotNull((bench.home.screen as? Screen.HandingOff)?.model)
        refresh()
    }

    /** Adds a seed layer in a colour the palette lacks, which the next render has to remove. */
    private fun addLostSeed() {
        val handoff = bench.repository.folder("hero").handoffFile(zoned)
        val sprite = AseCodec.read(handoff)
        val frames = sprite.frames.map { frame ->
            val image = IndexedRaster.of(sprite.width, sprite.height) { _, _ -> sprite.palette.size }
            frame.copy(cels = frame.cels + AseCel(sprite.layers.size, image))
        }
        val layers = sprite.layers + AseLayer(HandoffMerge.SEED, editable = false)
        val palette = sprite.palette + Argb.of(1, 2, 3)
        AseCodec.write(sprite.copy(palette = palette, layers = layers, frames = frames), handoff)
    }

    private fun art() = panel.state.clips.first().art

    private fun refresh() = runBlocking { panel.refresh() }

    private fun render() = runBlocking { panel.render() }

    /** The artist's part: the first [frames] frames' drafts copied into the `art` layer, all of them by default. */
    private fun paint(clip: Clip, frames: Int = Int.MAX_VALUE) {
        val handoff = bench.repository.folder("hero").handoffFile(clip)
        val sprite = AseCodec.read(handoff)
        val draft = sprite.layers.indexOfFirst { it.name == HandoffMerge.DRAFT }
        val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
        val painted = sprite.frames.mapIndexed { index, frame ->
            val cels = frame.cels.filter { it.layerIndex != art }
            val copy = frame.cels.single { it.layerIndex == draft }.copy(layerIndex = art)
            frame.copy(cels = if (index < frames) cels + copy else cels)
        }
        AseCodec.write(sprite.copy(frames = painted), handoff)
    }
}
