package com.roto.app

import com.roto.app.ClipBench.Companion.CLIP
import com.roto.core.ase.AseCodec
import com.roto.core.export.AnimationFormat
import com.roto.core.export.BackgroundMapping
import com.roto.core.framebox.ScaleMarks
import com.roto.core.framebox.ScaleSettings
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.palette.PaletteCodec
import com.roto.core.profile.Profile
import com.roto.core.settings.SettingsStore
import com.roto.core.zone.Zone
import com.roto.core.zone.ZoneSample
import com.roto.core.zone.ZoneSettings
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ExportModelTest {

    private lateinit var tempRoot: Path
    private lateinit var bench: ClipBench
    private lateinit var panel: HandoffModel

    private val zoned = CLIP.copy(zoning = ZoneSettings(listOf(Zone("body", "skin", listOf(ZoneSample(0, 14, 20))))))
    private val scale = ScaleSettings(bodyHeight = 30, marks = ScaleMarks(CLIP.id, 0, headTopY = 10, feetY = 39))
    private val offPalette = Argb.of(250, 10, 10)

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-export")
        bench = ClipBench(tempRoot)
        open()
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `without a handoff the export is blocked and writes nothing`() {
        val model = watch()

        assertContains(model.blocked.orEmpty(), "has no handoff yet; render it first")
        assertEquals(model.blocked, model.exportBlocked)
        runBlocking { model.export() }

        assertNull(model.result)
        assertNull(model.paintedLine)
        assertFalse(Files.exists(exports()))
    }

    @Test
    fun `an export writes the watched clip and offers to show it`() {
        render()
        paint()
        val model = watch()
        assertNull(model.blocked)

        runBlocking { model.export() }

        val file = exports().resolve("walk_EAST.gif")
        assertEquals(file, model.result)
        assertTrue(Files.isRegularFile(file))
        assertFalse(model.running)
        assertNull(model.message)
        assertEquals(PlatformFolder.current().action, model.revealLabel)
        runBlocking { model.showInFolder() }
        assertContains(bench.commands.single().last(), exports().toString())
    }

    @Test
    fun `a capable ffmpeg offers WebP, asked once, and exports it`() {
        render()
        val model = watch()
        assertEquals(emptyMap(), model.unavailableFormats)

        model.chooseFormat(AnimationFormat.WEBP)
        runBlocking { model.export() }

        val file = exports().resolve("walk_EAST_draft.webp")
        assertEquals(file, model.result)
        assertContentEquals(ClipBench.STILL_WEBP, Files.readAllBytes(file))
        watch(mirrored = true)
        watch()
        assertEquals(1, bench.encoderProbes)
    }

    @Test
    fun `without a WebP encoder the choice is off with the reason, and GIF and APNG still export`() {
        bench.encoders = ""
        render()
        val model = watch()

        val reason = assertNotNull(model.unavailableFormats[AnimationFormat.WEBP])
        assertContains(reason, "libwebp_anim")
        assertEquals(setOf(AnimationFormat.WEBP), model.unavailableFormats.keys)
        model.chooseFormat(AnimationFormat.WEBP)
        assertEquals(AnimationFormat.GIF, model.format)

        listOf(AnimationFormat.GIF, AnimationFormat.APNG).forEach {
            model.chooseFormat(it)
            runBlocking { model.export() }
            assertTrue(Files.isRegularFile(assertNotNull(model.result)))
        }
        assertNull(model.message)
    }

    @Test
    fun `the ffmpeg version caveat shows for WebP only`() {
        render()
        val model = watch()
        assertNull(model.formatNote)

        model.chooseFormat(AnimationFormat.WEBP)

        assertContains(assertNotNull(model.formatNote), "fixed ffmpeg version")
    }

    @Test
    fun `a mirrored watch exports the mirrored facing`() {
        render()
        paint()
        runBlocking { panel.setMirror(zoned, true) }
        val model = watch(mirrored = true)

        runBlocking { model.export() }

        assertEquals(exports().resolve("walk_WEST.gif"), model.result)
    }

    @Test
    fun `a failed write shows the message as it is, and a new choice clears it`() {
        render()
        val model = watch()
        exports().writeText("not a folder")

        runBlocking { model.export() }

        assertNotNull(model.message)
        assertNull(model.result)
        assertFalse(model.running)
        model.chooseFormat(AnimationFormat.APNG)
        assertNull(model.message)
    }

    @Test
    fun `a new choice drops the earlier result`() {
        render()
        val model = watch()
        runBlocking { model.export() }

        model.chooseScale(2)

        assertNull(model.result)
    }

    @Test
    fun `the scale starts at 4, and the chosen one is restored on the next open`() {
        render()
        val model = watch()
        assertEquals(4, model.scale)

        model.chooseScale(6)

        assertEquals(6, bench.home.state.settings.exportScale)
        assertEquals(6, SettingsStore(tempRoot.resolve("settings.json")).load().exportScale)
        panel.stopWatching()
        assertEquals(6, watch().scale)

        model.chooseScale(99)
        assertEquals(16, model.scale)
    }

    @Test
    fun `the painted line counts the frames as the retime publishes them`() {
        render()
        val model = watch()
        val total = assertNotNull(panel.retiming).totalFrames
        assertEquals("0 of $total frames painted; the rest show the draft", model.paintedLine)

        paint(frames = 1)
        runBlocking { model.refresh() }
        assertEquals("1 of $total frames painted; the rest show the draft", model.paintedLine)

        assertNotNull(panel.retiming).useFrames(2)
        runBlocking { panel.saveRetime() }
        assertSame(model, panel.exporting)
        assertEquals("1 of 2 frames painted; the rest show the draft", model.paintedLine)

        paint()
        runBlocking { model.refresh() }
        assertNull(model.paintedLine)
    }

    @Test
    fun `a GIF warns about frames under 20 ms`() {
        render()
        val model = watch()
        assertNull(model.shortFrameWarning)

        assertNotNull(panel.retiming).setSpeed(400)
        runBlocking { panel.saveRetime() }

        assertEquals("Frames shorter than 20 ms play as 100 ms in most browsers", model.shortFrameWarning)
        model.chooseFormat(AnimationFormat.APNG)
        assertNull(model.shortFrameWarning)
    }

    @Test
    fun `an off-palette background offers to add the colour`() {
        useHexPalette()
        render()
        val model = watch()

        runBlocking { model.chooseBackground(offPalette) }

        val offer = assertNotNull(model.offer)
        assertEquals(offPalette, offer.mapping.requested)
        assertTrue(offer.mapping.used in palette())
        assertNull(offer.unavailable)
        runBlocking { model.addToPalette() }
        assertTrue(offPalette in palette())
        assertNull(model.offer)
        assertEquals(offPalette, model.background)
    }

    @Test
    fun `a palette that cannot take the colour says why and is left alone`() {
        render()
        val model = watch()
        val before = bench.game.resolve("palette.gpl").readText()

        runBlocking { model.chooseBackground(offPalette) }

        val offer = assertNotNull(model.offer)
        assertEquals(BackgroundMapping(offPalette, offer.mapping.used), offer.mapping)
        assertContains(assertNotNull(offer.unavailable), "not a .hex file")
        runBlocking { model.addToPalette() }
        assertEquals(before, bench.game.resolve("palette.gpl").readText())
    }

    @Test
    fun `a palette colour or transparency makes no offer`() {
        render()
        val model = watch()
        runBlocking { model.chooseBackground(offPalette) }

        runBlocking { model.chooseBackground(Argb.of(90, 58, 46)) }
        assertNull(model.offer)

        runBlocking { model.chooseBackground(offPalette) }
        runBlocking { model.chooseBackground(null) }
        assertNull(model.offer)
        assertNull(model.background)
    }

    @Test
    fun `a typed colour becomes the background, and a malformed one blocks the export with the reason`() {
        render()
        val model = watch()

        runBlocking { model.typeBackground("#FA0A0A") }

        assertEquals("#FA0A0A", model.colourText)
        assertEquals(offPalette, model.background)
        assertNotNull(model.offer)
        assertNull(model.exportBlocked)

        runBlocking { model.typeBackground("#fa0") }

        assertEquals("Colour '#fa0' is not #rrggbb", model.colourProblem)
        assertEquals(model.colourProblem, model.exportBlocked)
        assertNull(model.blocked)
        runBlocking { model.export() }
        assertNull(model.result)

        runBlocking { model.typeBackground("") }

        assertNull(model.colourProblem)
        assertNull(model.background)
        assertNull(model.offer)
    }

    @Test
    fun `a picked colour shows as typed, and transparency empties the field`() {
        render()
        val model = watch()
        runBlocking { model.typeBackground("nonsense") }

        runBlocking { model.chooseBackground(offPalette) }

        assertEquals("#fa0a0a", model.colourText)
        assertNull(model.colourProblem)
        runBlocking { model.chooseBackground(null) }
        assertEquals("", model.colourText)
    }

    @Test
    fun `the palette to pick from follows an added colour`() {
        useHexPalette()
        render()
        val model = watch()
        assertEquals(palette().colors, model.paletteColours)

        runBlocking { model.chooseBackground(offPalette) }
        runBlocking { model.addToPalette() }

        assertEquals(palette().colors, model.paletteColours)
        assertContains(model.paletteColours, offPalette)
    }

    @Test
    fun `the model follows the watched clip and goes when playback stops`() {
        render()
        val model = watch()
        assertSame(model, watch())

        val mirrored = watch(mirrored = true)
        assertNotSame(model, mirrored)

        panel.stopWatching()
        assertNull(panel.exporting)

        val other = zoned.copy(facing = "WEST")
        bench.save(Profile(listOf("skin"), scale, listOf(zoned, other)))
        val east = watch()
        runBlocking { panel.watch(other) }
        assertNotSame(east, panel.exporting)
        assertContains(assertNotNull(panel.exporting).blocked.orEmpty(), "has no handoff yet; render it first")
    }

    private fun open() {
        bench.save(Profile(listOf("skin"), scale, listOf(zoned)))
        bench.home.handOff()
        panel = assertNotNull((bench.home.screen as? Screen.HandingOff)?.model)
        runBlocking { panel.refresh() }
    }

    private fun useHexPalette() {
        val colours = PaletteCodec.read(bench.game.resolve("palette.gpl"))
        PaletteCodec.write(colours, bench.game.resolve("palette.hex"))
        val config = bench.game.resolve("roto.json")
        config.writeText(config.readText().replace("palette.gpl", "palette.hex"))
        bench.home.openProject(bench.game)
        open()
    }

    private fun palette() = PaletteCodec.read(bench.game.resolve("palette.hex"))

    private fun exports(): Path = bench.repository.folder("hero").exportsFolder

    private fun render() = runBlocking { panel.render() }

    private fun watch(mirrored: Boolean = false): ExportModel {
        runBlocking { panel.watch(zoned, mirrored) }
        return assertNotNull(panel.exporting)
    }

    /** Copies the first [frames] frames' drafts into the `art` layer, all of them by default. */
    private fun paint(frames: Int = Int.MAX_VALUE) {
        val handoff = bench.repository.folder("hero").handoffFile(zoned)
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
