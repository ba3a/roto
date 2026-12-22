package com.roto.cli

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.cache.RasterSequenceCacheCodec
import com.roto.core.framebox.ScaleMarks
import com.roto.core.framebox.ScaleSettings
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.mask.MaskSettings
import com.roto.core.model.ModelClip
import com.roto.core.model.ModelFrame
import com.roto.core.model.ModelRepository
import com.roto.core.preset.PresetLibrary
import com.roto.core.process.ProcessResult
import com.roto.core.process.ProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileRepository
import com.roto.core.profile.TimeRange
import com.roto.core.project.Project
import com.roto.core.publish.Retime
import com.roto.core.seed.HalfCycle
import com.roto.core.seed.SeedSettings
import com.roto.core.settings.Settings
import com.roto.core.settings.SettingsStore
import com.roto.core.variant.RampSwapPair
import com.roto.core.variant.VariantOf
import com.roto.core.zone.Zone
import com.roto.core.zone.ZoneSample
import com.roto.core.zone.ZoneSettings
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CliTest {

    private lateinit var tempRoot: Path
    private lateinit var game: Path
    private lateinit var library: Path
    private lateinit var repository: ProfileRepository
    private lateinit var settings: SettingsStore

    private val out = ByteArrayOutputStream()
    private val err = ByteArrayOutputStream()
    private val commands = mutableListOf<List<String>>()
    private var encoders = " V....D libwebp_anim         libwebp WebP image"

    /** Stands in for `ffmpeg`, `ffprobe` and the project's `sync` hook. */
    private val runner = ProcessRunner { command, _ ->
        commands += command
        when {
            command.last() == "-version" -> result("ffmpeg version 7.1")
            command.first() == "ffprobe" -> result(PROBE)
            "-encoders" in command -> result(encoders)
            "libwebp_anim" in command -> {
                Path.of(command.last()).writeBytes(STILL_WEBP)
                result("")
            }
            command.first() == "ffmpeg" -> {
                val entry = Path.of(command.last()).parent
                repeat(FRAMES) { PngCodec.write(frame(it), entry.resolve(RasterSequenceCacheCodec.fileName(it))) }
                result("")
            }
            else -> result("synced ${command.last()}\n")
        }
    }

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-cli")
        game = tempRoot.resolve("game").createDirectories()
        game.resolve("roto.json").writeText(ROTO_JSON)
        game.resolve("palette.gpl").writeText(PALETTE)
        game.resolve("ramps.json").writeText(RAMPS)
        library = tempRoot.resolve("library")
        settings = SettingsStore(tempRoot.resolve("settings").resolve("settings.json"))
        repository = ProfileRepository(library, "demo")
        repository.create("hero")
        repository.folder("hero").sourcesFolder.resolve(CLIP.source).writeBytes(byteArrayOf(1, 2, 3))
        repository.save("hero", PROFILE)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `render writes the handoff, and publish ships the art and runs the hook`() {
        assertEquals(Cli.SUCCESS, run("render", "hero"), errors())
        val handoff = repository.folder("hero").handoffFile(CLIP)
        assertContains(output(), "Rendered $handoff")

        paint(handoff)
        assertEquals(Cli.SUCCESS, run("publish", "hero"), errors())

        val frame = game.resolve("art/hero/walk_east/000.png")
        assertTrue(Files.isRegularFile(frame))
        assertContains(output(), "Published $frame")
        assertContains(output(), "synced hero")
        assertEquals(listOf("sync", "hero"), commands.last())
    }

    @Test
    fun `publish warns about finished clips a shared sheet lacks`() {
        run("render", "hero")
        paint(repository.folder("hero").handoffFile(CLIP))
        repository.create("villain")
        repository.save("villain", PROFILE)
        Files.copy(repository.folder("hero").handoffFile(CLIP), repository.folder("villain").handoffFile(CLIP))
        game.resolve("roto.json").writeText(
            ROTO_JSON.replaceFirst("{", """{ "formats": [{ "type": "sheet", "path": "art/atlas" }],"""),
        )

        assertEquals(Cli.SUCCESS, run("publish", "hero"), errors())

        assertContains(output(), "Published ${game.resolve("art/atlas.png")}")
        assertContains(output(), "never published, so not in the engine files: villain/walk_EAST")
    }

    @Test
    fun `the project defaults to the working folder and the library to the environment`() {
        val environment = mapOf(Arguments.LIBRARY_VARIABLE to library.toString())

        assertEquals(Cli.SUCCESS, cli(environment, workingDirectory = game).run(listOf("render", "hero")), errors())
    }

    @Test
    fun `without an option or variable the library chosen in the app is used`() {
        settings.save(Settings().withLibrary(library))

        assertEquals(Cli.SUCCESS, cli(workingDirectory = game).run(listOf("render", "hero")), errors())
    }

    @Test
    fun `a damaged settings file fails with the reason`() {
        Files.createDirectories(settings.file.parent)
        settings.file.writeText("{ \"library\": 3 }")

        assertEquals(Cli.FAILURE, cli(workingDirectory = game).run(listOf("render", "hero")))
        assertContains(errors(), "settings.json")
    }

    @Test
    fun `publishing before the art is painted fails with the reason`() {
        run("render", "hero")

        assertEquals(Cli.FAILURE, run("publish", "hero"))
        assertContains(errors(), "has no art yet")
    }

    @Test
    fun `status prints the matrix and the next step, the same on every run`() {
        assertEquals(Cli.SUCCESS, run("status", "hero"), errors())
        val first = output()
        assertContains(first, "walk")
        assertContains(first, "setup")
        assertContains(first, "not filmed")
        assertContains(first, "Next: walk EAST (setup)")

        out.reset()
        assertEquals(Cli.SUCCESS, run("status", "hero"), errors())
        assertEquals(first, output())

        run("render", "hero")
        out.reset()
        assertEquals(Cli.SUCCESS, run("status", "hero"), errors())
        assertContains(output(), "painting 0/")
    }

    @Test
    fun `status shows a published clip and moves on to the next cell`() {
        run("render", "hero")
        paint(repository.folder("hero").handoffFile(CLIP))
        run("publish", "hero")
        out.reset()

        assertEquals(Cli.SUCCESS, run("status", "hero"), errors())
        assertContains(output(), "published")
        assertContains(output(), "Next: walk WEST (not filmed)")
    }

    @Test
    fun `status on a variant prints the base's cells`() {
        repository.create("hero_dark")
        repository.save("hero_dark", Profile(variant = VariantOf("hero", listOf(RampSwapPair("skin", "skin")))))
        run("render", "hero")
        paint(repository.folder("hero").handoffFile(CLIP))

        assertEquals(Cli.SUCCESS, run("status", "hero_dark"), errors())
        assertContains(output(), "finished")
        assertContains(output(), "Next: walk EAST (finished)")

    }

    @Test
    fun `status without a profile or with an unknown option is a usage error`() {
        assertEquals(Cli.USAGE, cli().run(listOf("status", "--project", game.toString())))
        assertEquals(Cli.USAGE, cli().run(listOf("status", "hero", "--out", "x")))
        assertEquals(Cli.USAGE, cli().run(listOf("status", "hero", "--preset", "blank")))
    }

    @Test
    fun `check is clean with no handoff and reports skipped frames of an unpainted one`() {
        assertEquals(Cli.SUCCESS, run("check", "hero"), errors())
        assertEquals(LintFormatter.CLEAN, output().trim())

        run("render", "hero")
        out.reset()
        assertEquals(Cli.SUCCESS, run("check", "hero"), errors())
        assertContains(output(), "walk_EAST: skipped unpainted frames 1, 2, 3")
    }

    @Test
    fun `check exits 1 on findings, in a fixed order, and changes no file`() {
        run("render", "hero")
        val handoff = repository.folder("hero").handoffFile(CLIP)
        paint(handoff, offPalette = true)
        val before = Files.readAllBytes(handoff)
        val files = Files.walk(tempRoot).use { stream -> stream.filter { Files.isRegularFile(it) }.toList() }
        val bytes = files.map { Files.readAllBytes(it) }
        out.reset()

        assertEquals(Cli.FAILURE, run("check", "hero"), errors())
        val first = output()
        assertContains(first, "OffPalette walk_EAST frame 1 pixel ")
        assertContains(first, "OffPalette: ")
        out.reset()
        assertEquals(Cli.FAILURE, run("check", "hero"), errors())

        assertEquals(first, output())
        assertContentEquals(before, Files.readAllBytes(handoff))
        files.forEachIndexed { i, file -> assertContentEquals(bytes[i], Files.readAllBytes(file), file.toString()) }
        assertEquals(files, Files.walk(tempRoot).use { stream -> stream.filter { Files.isRegularFile(it) }.toList() })
    }

    @Test
    fun `check reports an unreadable handoff and exits 1`() {
        run("render", "hero")
        repository.folder("hero").handoffFile(CLIP).writeBytes(byteArrayOf(1, 2, 3))
        out.reset()

        assertEquals(Cli.FAILURE, run("check", "hero"))
        assertContains(output(), "walk_EAST: unreadable: ")
        assertContains(output(), "Unreadable: 1")
    }

    @Test
    fun `check without a profile or with an unknown option is a usage error`() {
        assertEquals(Cli.USAGE, cli().run(listOf("check", "--project", game.toString())))
        assertEquals(Cli.USAGE, cli().run(listOf("check", "hero", "--preset", "blank")))
    }

    @Test
    fun `init creates a loadable project from a built-in preset`() {
        val folder = tempRoot.resolve("fresh")

        assertEquals(Cli.SUCCESS, init(folder, "blank", "fresh"), errors())

        assertEquals("fresh", Project.open(folder).config.id)
        assertContains(output(), "Created project fresh")
    }

    @Test
    fun `init creates a project from a user preset`() {
        val bundle = tempRoot.resolve("mine.rotopreset")
        assertEquals(Cli.SUCCESS, export(bundle, scaffolded()), errors())
        val folder = tempRoot.resolve("second")
        PresetLibrary.standard(settings.configFolder).add(bundle)

        assertEquals(Cli.SUCCESS, init(folder, "mine", "second"), errors())

        assertEquals("second", Project.open(folder).config.id)
    }

    @Test
    fun `init fails for an unknown preset and for an existing project`() {
        val folder = tempRoot.resolve("fresh")
        assertEquals(Cli.FAILURE, init(folder, "nope", "fresh"))
        assertContains(errors(), "No preset 'nope'")

        assertEquals(Cli.FAILURE, init(game, "blank", "demo"))
        assertContains(errors(), "already exists")
    }

    @Test
    fun `init without its options is a usage error`() {
        assertEquals(Cli.USAGE, cli().run(listOf("init", tempRoot.resolve("x").toString())))
        assertContains(errors(), "init needs --preset")
    }

    @Test
    fun `export writes a bundle of the project and fails without one`() {
        val bundle = tempRoot.resolve("mine.rotopreset")

        assertEquals(Cli.SUCCESS, export(bundle, scaffolded()), errors())
        assertTrue(Files.isRegularFile(bundle))
        assertEquals(Cli.FAILURE, export(bundle, tempRoot))
        assertContains(errors(), "holds no roto.json")
    }

    @Test
    fun `a missing project, profile or clip fails with the reason`() {
        assertEquals(Cli.FAILURE, run("render", "hero", project = tempRoot))
        assertContains(errors(), "holds no roto.json")

        assertEquals(Cli.FAILURE, run("render", "villain"))
        assertContains(errors(), "No profile 'villain'")

        repository.save("hero", Profile())
        assertEquals(Cli.FAILURE, run("render", "hero"))
        assertContains(errors(), "nothing to render")
    }

    @Test
    fun `a malformed command line prints the usage and exits with the usage code`() {
        assertEquals(Cli.USAGE, cli(workingDirectory = game).run(listOf("draw")))
        assertContains(errors(), "Unknown command 'draw'")
        assertContains(errors(), "Usage: roto")
    }

    @Test
    fun `import-model imports a PNG folder, and needs replace for an existing key`() {
        val folder = tempRoot.resolve("walk_EAST").createDirectories()
        repeat(2) { PngCodec.write(Raster.of(20, 40) { _, _ -> Argb.of(10 * it, 0, 0) }, folder.resolve("$it.png")) }

        assertEquals(Cli.SUCCESS, importModel(folder), errors())
        assertContains(output(), "Imported model walk_EAST")
        assertTrue(Files.isRegularFile(repository.folder("hero").modelFolder("walk_EAST").resolve("model.json")))

        assertEquals(Cli.FAILURE, importModel(folder))
        assertContains(errors(), "already exists")
        assertEquals(Cli.SUCCESS, importModel(folder, "--replace"), errors())
    }

    @Test
    fun `import-model fails for a source that names no action, and is a usage error without one`() {
        val folder = tempRoot.resolve("loose").createDirectories()
        PngCodec.write(Raster.of(20, 40) { _, _ -> Argb.of(1, 2, 3) }, folder.resolve("0.png"))

        assertEquals(Cli.FAILURE, importModel(folder))
        assertContains(errors(), "pass --action")
        assertEquals(Cli.SUCCESS, importModel(folder, "--action", "walk", "--facing", "WEST"), errors())

        assertEquals(Cli.USAGE, cli().run(listOf("import-model", "hero", "--project", game.toString())))
        assertContains(errors(), "No model source given")
    }

    @Test
    fun `animate exports every rendered clip and notes a draft and an unrendered one`() {
        run("render", "hero")
        repository.save("hero", PROFILE.copy(clips = listOf(CLIP, CLIP.copy(facing = "WEST"))))
        out.reset()

        assertEquals(Cli.SUCCESS, animate("hero"), errors())

        val file = repository.folder("hero").exportsFolder.resolve("walk_EAST_draft.gif")
        assertEquals(
            listOf(
                "Exported $file",
                "Note: a draft: 0 of 8 frames painted; the rest show the draft",
                "Skipped: walk_WEST of hero has no handoff yet; render it first",
            ),
            output().lines().filter { it.isNotEmpty() },
        )
        assertEquals(80, ByteBuffer.wrap(Files.readAllBytes(file), 6, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt())
    }

    @Test
    fun `animate writes the clip, format, scale and background asked for, and notes a mapped colour`() {
        game.resolve("roto.json").writeText(MIRRORING_JSON)
        repository.save("hero", PROFILE.copy(clips = listOf(CLIP.copy(mirror = true))))
        run("render", "hero")
        paint(repository.folder("hero").handoffFile(CLIP))
        out.reset()

        val code = animate("hero", "--clip", "walk_WEST", "--format", "apng", "--scale=2", "--background", "#000000")

        assertEquals(Cli.SUCCESS, code, errors())
        val file = repository.folder("hero").exportsFolder.resolve("walk_WEST.png")
        assertEquals(
            listOf("Note: background #000000 is not in the palette; used #5a3a2e", "Exported $file"),
            output().lines().filter { it.isNotEmpty() },
        )
        assertEquals(40, PngCodec.read(file).width)
        assertEquals(1, Files.list(file.parent).use { it.count() })
    }

    @Test
    fun `animate on a variant exports its base's clips into the variant's folder`() {
        repository.create("hero_dark")
        repository.save("hero_dark", Profile(variant = VariantOf("hero", listOf(RampSwapPair("skin", "skin")))))
        run("render", "hero")

        assertEquals(Cli.SUCCESS, animate("hero_dark"), errors())

        assertTrue(Files.isRegularFile(repository.folder("hero_dark").exportsFolder.resolve("walk_EAST_draft.gif")))
        assertFalse(Files.exists(repository.folder("hero").exportsFolder))
    }

    @Test
    fun `animate exports a model asked for by name, and fails with the reason for one not stored`() {
        val frame = ModelFrame(Raster.of(4, 4) { x, _ -> if (x < 2) Argb.of(90, 58, 46) else Argb.TRANSPARENT }, 120)
        ModelRepository(repository.folder("hero")).save(ModelClip("walk", "EAST", listOf(frame), true, "walk.png"))

        assertEquals(Cli.SUCCESS, animate("hero", "--model", "walk_EAST", "--format", "ase", "--scale", "1"), errors())

        val file = repository.folder("hero").exportsFolder.resolve("walk_EAST_model.ase")
        assertEquals(listOf("Exported $file"), output().lines().filter { it.isNotEmpty() })
        assertEquals(listOf(120), AseCodec.read(file).frames.map { it.durationMs })

        assertEquals(Cli.FAILURE, animate("hero", "--model", "run_EAST"))
        assertContains(errors(), "There is no model run_EAST")
    }

    @Test
    fun `animate fails with the reason when nothing can be exported`() {
        assertEquals(Cli.FAILURE, animate("hero"))
        assertContains(output(), "Skipped: walk_EAST of hero has no handoff yet")
        assertContains(errors(), "Nothing to export")

        assertEquals(Cli.FAILURE, animate("hero", "--clip", "walk_EAST"))
        assertContains(errors(), "walk_EAST of hero has no handoff yet; render it first")

        assertEquals(Cli.FAILURE, animate("hero", "--clip", "walk_WEST"))
        assertContains(errors(), "No clip 'walk_WEST'")
        assertFalse(Files.exists(repository.folder("hero").exportsFolder))
    }

    @Test
    fun `an export the clip cannot give exits 1 with its reason`() {
        run("render", "hero")
        repository.save("hero", PROFILE.copy(clips = listOf(CLIP.copy(retime = Retime(keep = listOf(9))))))

        assertEquals(Cli.FAILURE, animate("hero"))

        assertContains(errors(), "roto: walk_EAST: Retime keeps frame 9")
    }

    @Test
    fun `animate writes a WebP through the runner when ffmpeg can`() {
        run("render", "hero")

        assertEquals(Cli.SUCCESS, animate("hero", "--format", "webp"), errors())

        val file = repository.folder("hero").exportsFolder.resolve("walk_EAST_draft.webp")
        assertContentEquals(STILL_WEBP, Files.readAllBytes(file))
        assertContains(output(), "Exported $file")
    }

    @Test
    fun `animate exits 1 with the reason when ffmpeg cannot write WebP`() {
        encoders = ""
        run("render", "hero")

        assertEquals(Cli.FAILURE, animate("hero", "--format", "webp"))

        assertContains(errors(), "roto: This ffmpeg has no libwebp_anim encoder, which WebP needs.")
        assertFalse(Files.exists(repository.folder("hero").exportsFolder))
    }

    @Test
    fun `animate with an invalid option is a usage error`() {
        assertEquals(Cli.USAGE, animate("hero", "--scale", "17"))
        assertContains(errors(), "--scale needs a whole number from 1 to 16")
        assertContains(errors(), "Usage: roto")
    }

    @Test
    fun `help prints the usage and succeeds`() {
        assertEquals(Cli.SUCCESS, cli(workingDirectory = game).run(listOf("--help")))
        assertContains(output(), "Usage: roto")
    }

    @Test
    fun `seed proposes the unpainted frames and prints one line per clip, then its notes`() {
        val handoff = halfPainted()

        assertEquals(Cli.SUCCESS, run("seed", "hero"), errors())

        assertEquals(listOf("walk_EAST: 4 of 8 frames seeded: 4 half-cycle"), output().trim().lines())
        assertTrue(AseCodec.read(handoff).layers.any { it.name == HandoffMerge.SEED })

        repository.save("hero", PROFILE)
        out.reset()
        assertEquals(Cli.SUCCESS, run("seed", "hero"), errors())
        assertEquals(
            listOf(
                "walk_EAST: 4 of 8 frames seeded: 4 carry-over",
                "  half-cycle skipped: it is off for this clip",
            ),
            output().trim().lines(),
        )
    }

    @Test
    fun `seed takes one clip by name, and fails without its handoff`() {
        assertEquals(Cli.FAILURE, seed("--clip", CLIP.id))
        assertContains(errors(), "Render the clip first")
        assertEquals(Cli.FAILURE, seed())

        halfPainted()

        assertEquals(Cli.SUCCESS, seed("--clip", CLIP.id), errors())
        assertEquals(Cli.FAILURE, seed("--clip", "run_EAST"))
        assertContains(errors(), "run_EAST")
    }

    @Test
    fun `seed refuses a variant and a malformed command line`() {
        repository.create("villain")
        repository.save("villain", Profile(variant = VariantOf("hero", emptyList())))

        assertEquals(Cli.FAILURE, run("seed", "villain"))
        assertContains(errors(), "a variant has no handoffs")
        assertEquals(Cli.USAGE, seed("--format", "gif"))
    }

    @Test
    fun `render notes a seed layer it had to remove`() {
        assertEquals(Cli.SUCCESS, run("render", "hero"), errors())
        addLostSeed()

        assertEquals(Cli.SUCCESS, run("render", "hero"), errors())

        assertContains(output(), "Note: walk_EAST: the seed layer was removed")
    }

    @Test
    fun `render prints an earlier clip's note when a later clip fails`() {
        assertEquals(Cli.SUCCESS, run("render", "hero"), errors())
        addLostSeed()
        repository.save("hero", PROFILE.copy(clips = listOf(CLIP, CLIP.copy(facing = "WEST", model = "walk_WEST"))))

        assertEquals(Cli.FAILURE, run("render", "hero"))

        assertContains(output(), "Note: walk_EAST: the seed layer was removed")
        assertContains(errors(), "walk_WEST")
    }

    /** Adds a seed layer in a colour the palette lacks, which the next render has to remove. */
    private fun addLostSeed() {
        val handoff = repository.folder("hero").handoffFile(CLIP)
        val sprite = AseCodec.read(handoff)
        val seeded = sprite.copy(
            palette = sprite.palette + OFF_PALETTE,
            layers = sprite.layers + AseLayer(HandoffMerge.SEED, editable = false),
            frames = sprite.frames.map { frame ->
                val image = IndexedRaster.of(sprite.width, sprite.height) { _, _ -> sprite.palette.size }
                frame.copy(cels = frame.cels + AseCel(sprite.layers.size, image))
            },
        )
        AseCodec.write(seeded, handoff)
    }

    private fun seed(vararg options: String): Int =
        cli().run(listOf("seed", "hero", "--project", game.toString(), "--library", library.toString()) + options)

    /** An 8 frame handoff with its first half painted, for a clip that seeds by flip. */
    private fun halfPainted(): Path {
        val seeding = CLIP.copy(loop = true, seed = SeedSettings(HalfCycle.FLIP))
        repository.save("hero", PROFILE.copy(clips = listOf(seeding)))
        val image = IndexedRaster.of(4, 4) { x, _ -> if (x == 1 || x == 2) 1 else 0 }
        val sprite = AseSprite(
            4,
            4,
            listOf(Argb.TRANSPARENT, Argb.of(90, 58, 46)),
            listOf(AseLayer(HandoffMerge.REFERENCE), AseLayer(HandoffMerge.DRAFT), AseLayer(HandoffMerge.ART)),
            List(8) { index ->
                val art = if (index < 4) listOf(AseCel(2, image)) else emptyList()
                AseFrame(100, listOf(AseCel(1, image)) + art)
            },
        )
        val handoff = repository.folder("hero").handoffFile(CLIP)
        AseCodec.write(sprite, handoff)
        return handoff
    }

    private fun cli(environment: Map<String, String> = emptyMap(), workingDirectory: Path = tempRoot) =
        Cli(print(out), print(err), environment, workingDirectory, runner, settings)

    /** A project made from a preset, whose output paths a bundle can name. */
    private fun scaffolded(): Path {
        val folder = tempRoot.resolve("base")
        assertEquals(Cli.SUCCESS, init(folder, "side-view", "base"), errors())
        return folder
    }

    private fun init(folder: Path, preset: String, id: String): Int =
        cli().run(listOf("init", folder.toString(), "--preset", preset, "--id", id))

    private fun importModel(source: Path, vararg options: String): Int =
        cli().run(
            listOf("import-model", "hero", source.toString(), "--project", game.toString()) +
                listOf("--library", library.toString()) + options,
        )

    private fun animate(profile: String, vararg options: String): Int =
        cli().run(
            listOf("animate", profile, "--project", game.toString(), "--library", library.toString()) + options,
        )

    private fun export(bundle: Path, project: Path): Int =
        cli().run(listOf("export", bundle.toString(), "--project", project.toString()))

    private fun run(command: String, profile: String, project: Path = game): Int =
        cli()
            .run(listOf(command, profile, "--project", project.toString(), "--library", library.toString()))

    /** The artist's part: every frame's draft copied into the `art` layer. */
    private fun paint(handoff: Path, offPalette: Boolean = false) {
        val sprite = AseCodec.read(handoff)
        val draft = sprite.layers.indexOfFirst { it.name == HandoffMerge.DRAFT }
        val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
        val frames = sprite.frames.map { frame ->
            frame.copy(cels = frame.cels + frame.cels.single { it.layerIndex == draft }.copy(layerIndex = art))
        }
        val colours = sprite.palette.mapIndexed { i, colour ->
            if (offPalette && i != sprite.transparentIndex) OFF_PALETTE else colour
        }
        AseCodec.write(sprite.copy(palette = colours, frames = frames), handoff)
    }

    private fun output() = out.toString(Charsets.UTF_8)

    private fun errors() = err.toString(Charsets.UTF_8)

    private fun print(stream: ByteArrayOutputStream) = PrintStream(stream, true, Charsets.UTF_8)

    private fun result(stdout: String) = ProcessResult(0, stdout.toByteArray(Charsets.UTF_8), "")

    private companion object {
        const val FRAMES = 12

        /** A bare RIFF WebP with no frame chunks, which is passed on as it is. */
        val STILL_WEBP = "RIFF\u0004\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)
        const val OFF_PALETTE = 0xFF010203.toInt()
        const val WIDTH = 80
        const val HEIGHT = 50
        const val TOP = 10
        const val BOTTOM = 39

        const val PROBE =
            """{ "streams": [{ "width": 80, "height": 50, "avg_frame_rate": "30/1", "duration": "1" }] }"""

        const val ROTO_JSON = """{
  "id": "demo",
  "palette": "palette.gpl",
  "ramps": "ramps.json",
  "facings": ["EAST", "WEST"],
  "actions": ["walk"],
  "canvas": { "width": 20, "height": 40, "groundRow": 39 },
  "output": "art/{profile}/{action}_{facing:lower}/{frame:000}.png",
  "manifest": "art/{profile}/{action}_{facing:lower}/clip.json",
  "afterPublish": ["sync", "{profile}"]
}
"""

        val MIRRORING_JSON = ROTO_JSON.replace(
            "\"actions\"",
            "\"mirrorPairs\": [[\"EAST\", \"WEST\"]],\n  \"actions\"",
        )

        const val PALETTE =
            "GIMP Palette\nName: Demo\n 90  58  46\tskin dark\n160 103  75\tskin\n224 169 138\tskin light\n"

        const val RAMPS = """{ "ramps": [{ "name": "skin", "colors": ["#5a3a2e", "#a0674b", "#e0a98a"] }] }"""

        /** Performed once across the frame, so its key frames are spread over the whole clip. */
        val CLIP = Clip(
            action = "walk",
            facing = "EAST",
            source = "walk.mov",
            trim = TimeRange(0, 400),
            mask = MaskSettings(lightnessWeight = 1.0),
            zoning = ZoneSettings(listOf(Zone("body", "skin", listOf(ZoneSample(frame = 0, x = 14, y = 20))))),
            loop = false,
        )

        val PROFILE = Profile(
            ramps = listOf("skin"),
            scale = ScaleSettings(bodyHeight = 30, marks = ScaleMarks(CLIP.id, 0, headTopY = TOP, feetY = BOTTOM)),
            clips = listOf(CLIP),
        )

        /** Frame [index]: a block lit from the left, moving 4 px a frame across a dark wall. */
        fun frame(index: Int): Raster {
            val left = 10 + 4 * index
            return Raster.of(WIDTH, HEIGHT) { x, y ->
                if (x in left until left + 8 && y in TOP..BOTTOM) {
                    Argb.of(230 - 10 * (x - left), 160 - 8 * (x - left), 120 - 6 * (x - left))
                } else {
                    Argb.of(70, 75, 80)
                }
            }
        }
    }
}
