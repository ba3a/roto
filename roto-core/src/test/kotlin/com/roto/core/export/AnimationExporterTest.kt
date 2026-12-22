package com.roto.core.export

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.handoff.HandoffFrame
import com.roto.core.handoff.HandoffMerge
import com.roto.core.handoff.HandoffRender
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.image.Raster
import com.roto.core.model.ModelClip
import com.roto.core.model.ModelFrame
import com.roto.core.model.ModelRepository
import com.roto.core.image.PngCodec
import com.roto.core.palette.Palette
import com.roto.core.process.FakeProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.TimeRange
import com.roto.core.project.Project
import com.roto.core.project.sampleConfig
import com.roto.core.publish.ArtFrames
import com.roto.core.publish.BaseProfile
import com.roto.core.publish.Retime
import com.roto.core.review.Flipbook
import com.roto.core.variant.RampSwapPair
import com.roto.core.variant.VariantOf
import com.roto.core.video.VideoToolException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnimationExporterTest {

    private lateinit var tempRoot: Path
    private lateinit var project: Project
    private lateinit var folder: ProfileFolder
    private lateinit var exporter: AnimationExporter

    private val black = Argb.of(0, 0, 0)
    private val red = Argb.of(200, 30, 30)
    private val white = Argb.of(255, 255, 255)
    private val blue = Argb.of(10, 20, 200)
    private val palette = Palette(listOf(black, red, white, blue))

    private val walk = Clip("walk", "EAST", "IMG_0412.MOV", TimeRange(0, 1_000))
    private val idle = Clip("idle", "SOUTH", "IMG_0420.MOV", TimeRange(0, 1_000), loop = false)
    private val profile = Profile(clips = listOf(walk, idle))
    private val still = AnimationOptions(scale = 1)

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-export")
        val root = tempRoot.resolve("game")
        root.resolve("palette").createDirectories()
        root.resolve("palette/p.hex").writeText("#000000\n#c81e1e\n#ffffff\n#0a14c8\n")
        root.resolve("palette/ramps.json").writeText(
            """{ "ramps": [{ "name": "skin", "colors": ["#c81e1e"] }, { "name": "dark", "colors": ["#0a14c8"] }] }""",
        )
        project = Project(root, sampleConfig().copy(palette = "palette/p.hex"))
        folder = ProfileFolder(tempRoot.resolve("library").resolve("faultory").resolve("worker"))
        exporter = AnimationExporter(project)
        handoff(walk, durations = listOf(120, 80, 100))
        handoff(idle, durations = listOf(500, 500), paintedFrames = 1)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    private fun source(clip: Clip, mirrored: Boolean = false) =
        ClipExport("worker", profile, folder, clip, mirrored)

    @Test
    fun `an art-complete clip exports under its own name into the exports folder`() {
        val result = exporter.export(source(walk), still)

        assertEquals(folder.path.resolve("exports/walk_EAST.gif"), result.file)
        assertEquals(3 to 3, result.painted to result.total)
        assertNull(result.mappedBackground)
        val gif = GifLayout(Files.readAllBytes(result.file))
        assertEquals(listOf(12, 8, 10), gif.frames.map { it.delay })
        assertEquals(0, gif.loopCount)
    }

    @Test
    fun `unpainted frames make a draft export that counts the painted ones`() {
        val before = exporter.read(source(idle))
        assertEquals(1 to 2, before.painted to before.total)
        assertTrue(before.isDraft)
        assertFalse(folder.exportsFolder.exists())

        val result = exporter.export(source(idle), AnimationOptions(AnimationFormat.APNG, scale = 2))

        assertEquals(folder.exportsFolder.resolve("idle_SOUTH_draft.png"), result.file)
        assertEquals(1 to 2, result.painted to result.total)
        val first = PngCodec.read(result.file)
        assertEquals(project.config.canvas.width * 2, first.width)
        assertEquals(red, first[4, 90])
    }

    @Test
    fun `only the frames a retime keeps decide the draft suffix and the count`() {
        val kept = idle.copy(retime = Retime(keep = listOf(0, 0)))

        val result = exporter.export(source(kept), still)

        assertEquals("idle_SOUTH.gif", result.file.name)
        assertEquals(2 to 2, result.painted to result.total)
    }

    @Test
    fun `retime and mirroring match what the flipbook shows`() {
        val retimed = walk.copy(retime = Retime(speedPercent = 50, keep = listOf(2, 0)))
        val shown = Flipbook.of(AseCodec.read(folder.handoffFile(walk)), walk.id, walk.loop, mirrored = true)
            .retimed(retimed.retime)

        val content = exporter.read(source(retimed, mirrored = true))
        val result = exporter.export(source(retimed, mirrored = true), still)

        assertEquals("walk_WEST.gif", result.file.name)
        assertEquals(listOf(200, 240), content.frames.frames.map { it.durationMs })
        assertEquals(shown.frames.map { it.image }, content.frames.frames.map { it.image })
        assertEquals(walk.loop, content.frames.loop)
        assertEquals(listOf(20, 24), GifLayout(Files.readAllBytes(result.file)).frames.map { it.delay })
    }

    @Test
    fun `a mirrored export needs a paired facing the profile has not filmed`() {
        val unpaired = assertFailsWith<IllegalArgumentException> { exporter.read(source(idle, mirrored = true)) }
        assertContains(unpaired.message.orEmpty(), "idle_SOUTH")

        val filmed = profile.copy(clips = profile.clips + walk.copy(facing = "WEST"))
        assertFailsWith<IllegalArgumentException> {
            exporter.read(ClipExport("worker", filmed, folder, walk, mirrored = true))
        }
    }

    @Test
    fun `a variant exports its base's clip recoloured into its own folder`() {
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        val variantFolder = ProfileFolder(folder.path.resolveSibling("worker_dark"))
        val source = ClipExport(
            "worker_dark", variant, variantFolder, walk, base = BaseProfile(profile, folder),
        )

        val result = exporter.export(source, AnimationOptions(AnimationFormat.APNG, scale = 1))

        assertEquals(variantFolder.exportsFolder.resolve("walk_EAST.png"), result.file)
        assertEquals(blue, PngCodec.read(result.file)[3, 50])
        assertFalse(folder.exportsFolder.exists())
    }

    @Test
    fun `an off-palette background is mapped to the nearest palette colour and reported`() {
        val nearWhite = Argb.of(240, 244, 238)

        assertEquals(BackgroundMapping(nearWhite, white), exporter.mapping(nearWhite))
        val result = exporter.export(source(walk), AnimationOptions(AnimationFormat.APNG, 1, nearWhite))

        assertEquals(BackgroundMapping(nearWhite, white), result.mappedBackground)
        assertEquals(white, PngCodec.read(result.file)[30, 50])
    }

    @Test
    fun `a palette colour as background is used as it is`() {
        assertNull(exporter.mapping(blue))

        val result = exporter.export(source(walk), AnimationOptions(AnimationFormat.APNG, 1, blue))

        assertNull(result.mappedBackground)
        assertEquals(blue, PngCodec.read(result.file)[30, 50])
    }

    @Test
    fun `the filmed clips of a profile, or of a variant's base, are what it exports`() {
        val own = exporter.filmed("worker", profile, folder)
        assertEquals(listOf(walk, idle), own.map { it.clip })
        assertTrue(own.none { it.mirrored })

        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        val variantFolder = ProfileFolder(folder.path.resolveSibling("worker_dark"))
        val based = exporter.filmed("worker_dark", variant, variantFolder, BaseProfile(profile, folder))

        assertEquals(listOf(walk, idle), based.map { it.clip })
        assertTrue(based.all { it.profileId == "worker_dark" && it.folder === variantFolder })
        assertTrue(based.all { exporter.missing(it) == null })
    }

    @Test
    fun `a name picks a filmed clip or the mirrored facing of an opted-in one`() {
        val opted = profile.copy(clips = listOf(walk.copy(mirror = true), idle))
        val filmed = exporter.filmed("worker", opted, folder)

        assertFalse(assertNotNull(exporter.named("walk_EAST", filmed)).mirrored)
        val mirrored = assertNotNull(exporter.named("walk_WEST", filmed))
        assertTrue(mirrored.mirrored)
        assertEquals("walk_EAST", mirrored.clip.id)
        assertNull(exporter.named("walk_NORTH", filmed))
        assertNull(exporter.named("walk_WEST", exporter.filmed("worker", profile, folder)))
    }

    @Test
    fun `a clip with no handoff is missing and is refused`() {
        val unrendered = Clip("carry", "EAST", "IMG_0500.MOV", TimeRange(0, 1_000))

        assertEquals("carry_EAST of worker has no handoff yet; render it first", exporter.missing(source(unrendered)))
        assertNull(exporter.missing(source(walk)))
        assertFailsWith<IllegalArgumentException> { exporter.read(source(unrendered)) }
    }

    @Test
    fun `a model exports its stored frames, durations and loop under a name of its own`() {
        val frames = listOf(
            ModelFrame(Raster.of(8, 6) { x, _ -> if (x < 4) red else Argb.TRANSPARENT }, 90),
            ModelFrame(Raster.of(8, 6) { x, _ -> if (x >= 4) blue else Argb.TRANSPARENT }, 110),
        )
        ModelRepository(folder).save(ModelClip("walk", "EAST", frames, loop = false, origin = "walk.png"))
        val model = ModelExport(folder, "walk_EAST")

        val content = exporter.read(model)
        val result = exporter.export(model, AnimationOptions(AnimationFormat.APNG, scale = 1))

        assertNull(exporter.missing(model))
        assertEquals(frames.map { it.raster }, content.frames.frames.map { it.image })
        assertEquals(listOf(90, 110), content.frames.frames.map { it.durationMs })
        assertFalse(content.frames.loop)
        assertFalse(content.isDraft)
        assertEquals(folder.exportsFolder.resolve("walk_EAST_model.png"), result.file)
        assertEquals(2 to 2, result.painted to result.total)
    }

    @Test
    fun `a model exported as ase reads back as the same frames`() {
        val translucent = Argb.of(90, 200, 90, 128)
        val frames = listOf(
            ModelFrame(
                Raster.of(5, 4) { x, y -> if (x == y) translucent else if (x > y) red else Argb.TRANSPARENT },
                70,
            ),
            ModelFrame(Raster.of(5, 4) { x, _ -> if (x == 2) white else Argb.TRANSPARENT }, 130),
        )
        ModelRepository(folder).save(ModelClip("idle", "SOUTH", frames, loop = true, origin = "idle.png"))

        val options = AnimationOptions(AnimationFormat.ASE, scale = 1)
        val result = exporter.export(ModelExport(folder, "idle_SOUTH"), options)

        assertEquals("idle_SOUTH_model.ase", result.file.name)
        val sprite = AseCodec.read(result.file)
        assertEquals(listOf(70, 130), sprite.frames.map { it.durationMs })
        assertEquals(listOf("art"), sprite.layers.map { it.name })
        val shown = sprite.frames.map { Raster.fromArgbArray(5, 4, ArtFrames.layerPixels(sprite, it, 0, true)) }
        assertEquals(frames.map { it.raster }, shown)
    }

    @Test
    fun `a model that is not stored is missing and is refused`() {
        val absent = ModelExport(folder, "run_EAST")

        assertEquals("There is no model run_EAST", exporter.missing(absent))
        assertFailsWith<IllegalArgumentException> { exporter.read(absent) }
    }

    @Test
    fun `a WebP export is written through the runner passed in`() {
        val runner = webpRunner(encoders = " V....D libwebp_anim         libwebp WebP image")
        val webp = AnimationExporter(project, runner)
        assertNull(webp.unavailableReason(AnimationFormat.WEBP))

        val result = webp.export(source(walk), AnimationOptions(AnimationFormat.WEBP, scale = 1))

        assertEquals(folder.exportsFolder.resolve("walk_EAST.webp"), result.file)
        assertContentEquals(stillWebp, Files.readAllBytes(result.file))
        assertEquals(1, runner.commands.count { "-encoders" in it })
        assertEquals(1, runner.commands.count { "libwebp_anim" in it })
    }

    @Test
    fun `an ffmpeg that cannot write WebP refuses it with the reason, and the other formats need none`() {
        val runner = webpRunner(encoders = " V....D libwebp              libwebp WebP image")
        val incapable = AnimationExporter(project, runner)
        val reason = assertNotNull(incapable.unavailableReason(AnimationFormat.WEBP))
        assertContains(reason, "libwebp_anim")

        val error = assertFailsWith<VideoToolException> {
            incapable.export(source(walk), AnimationOptions(AnimationFormat.WEBP, scale = 1))
        }
        assertEquals(reason, error.message)
        assertFalse(folder.exportsFolder.exists())

        listOf(AnimationFormat.GIF, AnimationFormat.APNG).forEach {
            assertNull(incapable.unavailableReason(it))
            assertTrue(incapable.export(source(walk), AnimationOptions(it, scale = 1)).file.exists())
        }
        assertEquals(1, runner.commands.size)
    }

    /** A bare RIFF WebP with no frame chunks, which is passed on as it is. */
    private val stillWebp = WebpLayout.file()

    /** An `ffmpeg` listing [encoders] and writing [stillWebp] where asked. */
    private fun webpRunner(encoders: String) = FakeProcessRunner { command ->
        if ("-encoders" in command) {
            FakeProcessRunner.success(encoders)
        } else {
            Path.of(command.last()).writeBytes(stillWebp)
            FakeProcessRunner.success()
        }
    }

    @Test
    fun `a failed write raises the IOException and leaves no partial file`() {
        val target = folder.exportsFolder.resolve("walk_EAST.gif")
        target.resolve("occupied").createDirectories()

        val error = assertFailsWith<IOException> { exporter.export(source(walk), still) }

        assertTrue(error.message.orEmpty().isNotBlank())
        assertEquals(listOf(target), folder.exportsFolder.listDirectoryEntries())
    }

    @Test
    fun `a clip without a handoff, a bad retime and an oversize scale fail with a reason`() {
        val unrendered = Clip("carry", "EAST", "IMG_0500.MOV", TimeRange(0, 1_000))
        val missing = assertFailsWith<IllegalArgumentException> { exporter.export(source(unrendered), still) }
        assertContains(missing.message.orEmpty(), "carry_EAST of worker has no handoff yet; render it first")

        val beyond = walk.copy(retime = Retime(keep = listOf(3)))
        val retime = assertFailsWith<IllegalArgumentException> { exporter.export(source(beyond), still) }
        assertContains(retime.message.orEmpty(), "walk_EAST: Retime keeps frame 3")

        val wide = Project(project.root, project.config.copy(canvas = project.config.canvas.copy(width = 400)))
        handoff(walk, durations = listOf(100), canvasWidth = 400)
        val oversize = assertFailsWith<IllegalArgumentException> {
            AnimationExporter(wide).export(source(walk), AnimationOptions(scale = 16))
        }
        assertContains(oversize.message.orEmpty(), "4096")
        assertFalse(folder.exportsFolder.exists())
    }

    /** A handoff for [clip] with [durations], its first [paintedFrames] frames painted: a red block left of centre. */
    private fun handoff(
        clip: Clip,
        durations: List<Int>,
        paintedFrames: Int = durations.size,
        canvasWidth: Int = project.config.canvas.width,
    ) {
        val height = project.config.canvas.height
        val blank = IndexedRaster(canvasWidth, height)
        val render = HandoffRender(palette, canvasWidth, height, durations.map { HandoffFrame(it, blank, blank) })
        val sprite = HandoffMerge.merge(null, render).sprite
        val block = IndexedRaster.of(6, 10) { _, _ -> 2 }
        val frames = sprite.frames.mapIndexed { index, frame ->
            if (index < paintedFrames) frame.copy(cels = frame.cels + AseCel(2, block, x = 2, y = 45)) else frame
        }
        Files.createDirectories(folder.handoffFolder)
        AseCodec.write(sprite.copy(frames = frames), folder.handoffFile(clip))
    }
}
