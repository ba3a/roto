package com.roto.core.publish

import com.roto.core.ase.AseCodec
import com.roto.core.handoff.HandoffMerge
import com.roto.core.image.Argb
import com.roto.core.image.PngCodec
import com.roto.core.process.FakeProcessRunner
import com.roto.core.process.ProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.profile.TimeRange
import com.roto.core.variant.RampSwapPair
import com.roto.core.variant.VariantOf
import com.roto.core.project.Project
import com.roto.core.project.sampleConfig
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PublisherTest {

    private lateinit var tempRoot: Path
    private lateinit var project: Project
    private lateinit var folder: ProfileFolder
    private val runner = FakeProcessRunner { FakeProcessRunner.success("synced") }

    private val red = publishedRed

    private val walkEast = Clip("walk", "EAST", "IMG_0412.MOV", TimeRange(0, 1_000), mirror = true)
    private val idleSouth = Clip("idle", "SOUTH", "IMG_0420.MOV", TimeRange(0, 1_000), loop = false)
    private val profile = Profile(clips = listOf(walkEast, idleSouth))

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-publish")
        project = Project(tempRoot.resolve("game"), sampleConfig().copy(formats = emptyList()))
        folder = ProfileFolder(tempRoot.resolve("library").resolve("faultory").resolve("worker"))
        handoff(walkEast, durations = listOf(120, 80))
        handoff(idleSouth, durations = listOf(500))
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `frames and manifests land where roto json says, with the art's colours and durations`() {
        val report = publisher().publish("worker", profile, folder)

        val clipFolder = project.root.resolve("raw-art/worker/walk_east")
        val frame = PngCodec.read(clipFolder.resolve("000.png"))
        assertEquals(red, frame[3, 50])
        assertEquals(Argb.TRANSPARENT, frame[30, 50])
        val manifest = ClipManifestCodec.read(clipFolder.resolve("clip.json"))
        assertEquals(
            ClipManifest(
                action = "walk",
                facing = "EAST",
                source = "walk_EAST",
                mirrored = false,
                loop = true,
                frames = listOf(
                    ManifestFrame("raw-art/worker/walk_east/000.png", 120),
                    ManifestFrame("raw-art/worker/walk_east/001.png", 80),
                ),
            ),
            manifest,
        )
        assertEquals(false, ClipManifestCodec.read(project.root.resolve("raw-art/worker/idle_south/clip.json")).loop)
        assertEquals(2 + 1 + 2 + 1 + 1 + 1, report.files.size)
    }

    @Test
    fun `an opted-in clip is also published mirrored into its pair`() {
        publisher().publish("worker", profile, folder)

        val west = project.root.resolve("raw-art/worker/walk_west")
        val east = PngCodec.read(project.root.resolve("raw-art/worker/walk_east/000.png"))
        assertEquals(Mirror.flip(east), PngCodec.read(west.resolve("000.png")))
        val manifest = ClipManifestCodec.read(west.resolve("clip.json"))
        assertEquals("WEST" to "walk_EAST", manifest.facing to manifest.source)
        assertTrue(manifest.mirrored)
    }

    @Test
    fun `a retime publishes retimed frames and durations, mirrored too, and leaves the handoff alone`() {
        val retimed = walkEast.copy(retime = Retime(speedPercent = 200, keep = listOf(1, 1, 0)))
        val handoffBytes = Files.readAllBytes(folder.handoffFile(retimed))

        publisher().publish("worker", profile, folder, listOf(retimed))

        val east = ClipManifestCodec.read(project.root.resolve("raw-art/worker/walk_east/clip.json"))
        assertEquals(listOf(40, 40, 60), east.frames.map { it.durationMs })
        val west = ClipManifestCodec.read(project.root.resolve("raw-art/worker/walk_west/clip.json"))
        assertEquals(east.frames.map { it.durationMs }, west.frames.map { it.durationMs })
        val eastFrame = PngCodec.read(project.root.resolve("raw-art/worker/walk_east/002.png"))
        assertEquals(Mirror.flip(eastFrame), PngCodec.read(project.root.resolve("raw-art/worker/walk_west/002.png")))
        assertTrue(handoffBytes.contentEquals(Files.readAllBytes(folder.handoffFile(retimed))))
    }

    @Test
    fun `a keep index past the handoff stops the publish`() {
        val bad = walkEast.copy(retime = Retime(keep = listOf(2)))

        assertFailsWith<PublishException> { publisher().publish("worker", profile, folder, listOf(bad)) }
    }

    @Test
    fun `two publishes write identical bytes`() {
        val retimed = walkEast.copy(retime = Retime(speedPercent = 150))
        val files = publisher().publish("worker", profile, folder, listOf(retimed)).files
        val first = files.map { Files.readAllBytes(it) }
        publisher().publish("worker", profile, folder, listOf(retimed))

        files.zip(first).forEach { (file, bytes) -> assertTrue(bytes.contentEquals(Files.readAllBytes(file))) }
    }

    @Test
    fun `afterPublish runs last in the project root, its program found there`() {
        val report = publisher().publish("worker", profile, folder)

        val expectedProgram = project.root.resolve("gradlew.bat").toString()
        assertEquals(listOf(expectedProgram, ":editor:syncSkin", "--args=worker"), runner.commands.single())
        assertEquals(project.root, runner.directories.single())
        assertEquals("synced", report.hook?.stdout?.toString(Charsets.UTF_8))
    }

    @Test
    fun `a failing afterPublish is reported, the frames stay published`() {
        val failing = FakeProcessRunner { FakeProcessRunner.failure(1, "BUILD FAILED\nskin worker has no idle\n") }

        val publisher = publisher(running = failing)

        val error = assertFailsWith<PublishException> { publisher.publish("worker", profile, folder) }

        assertContains(error.message.orEmpty(), "exit code 1")
        assertContains(error.message.orEmpty(), "skin worker has no idle")
        assertTrue(project.root.resolve("raw-art/worker/walk_east/000.png").exists())
    }

    @Test
    fun `without an afterPublish command nothing runs`() {
        val quiet = Project(project.root, project.config.copy(afterPublish = emptyList()))

        assertNull(publisher(quiet).publish("worker", profile, folder).hook)
        assertEquals(emptyList(), runner.commands)
    }

    @Test
    fun `frames a longer earlier publish left behind are removed`() {
        val clipFolder = project.root.resolve("raw-art/worker/walk_east").createDirectories()
        listOf("002.png", "003.png", "notes.txt").forEach { clipFolder.resolve(it).writeText("old") }

        publisher().publish("worker", profile, folder)

        assertFalse(clipFolder.resolve("002.png").exists())
        assertFalse(clipFolder.resolve("003.png").exists())
        assertTrue(clipFolder.resolve("notes.txt").exists())
    }

    @Test
    fun `unfinished or impossible publishes stop before anything runs`() {
        handoff(idleSouth, durations = listOf(500, 500), paintedFrames = 1)
        val publisher = publisher()
        val unpainted = assertFailsWith<PublishException> { publisher.publish("worker", profile, folder) }
        assertContains(unpainted.message.orEmpty(), "Frame 2 of idle_SOUTH has no art yet")

        val unrendered = Clip("carry", "EAST", "IMG_0500.MOV", TimeRange(0, 1_000))
        val missing = assertFailsWith<PublishException> {
            publisher.publish("worker", profile, folder, listOf(unrendered))
        }
        assertContains(missing.message.orEmpty(), "render it first")

        val filmedWest = profile.copy(clips = profile.clips + Clip("walk", "WEST", "IMG_0414.MOV", TimeRange(0, 1_000)))
        assertFailsWith<PublishException> { publisher.publish("worker", filmedWest, folder, listOf(walkEast)) }

        val northMirror = Clip("walk", "NORTH", "IMG_0413.MOV", TimeRange(0, 1_000), mirror = true)
        assertFailsWith<PublishException> { publisher.publish("worker", profile, folder, listOf(northMirror)) }
        assertEquals(emptyList(), runner.commands)
    }

    @Test
    fun `a clip may be mirrored into its pair, until the pair is filmed`() {
        assertEquals("WEST", Mirror.target(project.config, profile, walkEast))
        assertNull(Mirror.target(project.config, profile, idleSouth))

        val filmedWest = profile.copy(clips = profile.clips + walkEast.copy(facing = "WEST", mirror = false))
        assertNull(Mirror.target(project.config, filmedWest, walkEast))
    }

    @Test
    fun `art progress counts the frames holding art`() {
        handoff(idleSouth, durations = listOf(500, 500, 500), paintedFrames = 2)

        val progress = ArtProgress.of(folder.handoffFile(idleSouth), idleSouth.id)

        assertEquals(ArtProgress.Painted(2, 3), progress)
        assertFalse(progress.finished)
        assertTrue(ArtProgress.of(folder.handoffFile(walkEast), walkEast.id).finished)
    }

    @Test
    fun `art progress tells a missing handoff from one it cannot read`() {
        val unrendered = Clip("carry", "EAST", "IMG_0500.MOV", TimeRange(0, 1_000))
        assertEquals(ArtProgress.NoHandoff, ArtProgress.of(folder.handoffFile(unrendered), unrendered.id))

        val damaged = folder.handoffFile(walkEast).also { it.writeText("not an ase") }
        val progress = ArtProgress.of(damaged, walkEast.id)

        assertTrue(progress is ArtProgress.Unreadable)
        assertFalse(progress.finished)
    }

    @Test
    fun `art progress names a handoff that lost its art layer`() {
        val sprite = AseCodec.read(folder.handoffFile(walkEast))
        val renamed = sprite.layers.map { if (it.name == HandoffMerge.ART) it.copy(name = "paint") else it }
        AseCodec.write(sprite.copy(layers = renamed), folder.handoffFile(walkEast))

        val progress = ArtProgress.of(folder.handoffFile(walkEast), walkEast.id)

        assertContains((progress as ArtProgress.Unreadable).reason, "no 'art' layer")
    }

    @Test
    fun `a variant publishes the base's finished clips only, recoloured and repeatable`() {
        handoff(idleSouth, durations = listOf(500, 500), paintedFrames = 1)
        val variantProject = variantProject()
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        val base = BaseProfile(profile, folder)

        val report = publisher(variantProject).publish("worker_dark", variant, folder, base = base)

        assertEquals(listOf("idle_SOUTH"), report.skipped)
        val clipFolder = variantProject.root.resolve("raw-art/worker_dark/walk_east")
        assertEquals(Argb.of(10, 20, 200), PngCodec.read(clipFolder.resolve("000.png"))[3, 50])
        val manifest = ClipManifestCodec.read(clipFolder.resolve("clip.json"))
        assertEquals("walk_EAST", manifest.source)
        val west = ClipManifestCodec.read(variantProject.root.resolve("raw-art/worker_dark/walk_west/clip.json"))
        assertEquals("walk_EAST", west.source)
        assertFalse(variantProject.root.resolve("raw-art/worker_dark/idle_south").exists())
        val first = report.files.map { Files.readAllBytes(it) }
        publisher(variantProject).publish("worker_dark", variant, folder, base = base)
        report.files.zip(first).forEach { (file, bytes) -> assertTrue(bytes.contentEquals(Files.readAllBytes(file))) }
    }

    @Test
    fun `a variant of a base with no finished clip stops`() {
        handoff(walkEast, durations = listOf(120, 80), paintedFrames = 1)
        handoff(idleSouth, durations = listOf(500), paintedFrames = 0)
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))

        val error = assertFailsWith<PublishException> {
            publisher(variantProject())
                .publish("worker_dark", variant, folder, base = BaseProfile(profile, folder))
        }

        assertEquals("Nothing to publish: no finished clip in the base profile", error.message)
    }

    @Test
    fun `a variant's skipped clips are told before a later step fails`() {
        handoff(idleSouth, durations = listOf(500, 500), paintedFrames = 1)
        val failing = FakeProcessRunner { FakeProcessRunner.failure(1, "BUILD FAILED\n") }
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        val base = BaseProfile(profile, folder)
        val told = mutableListOf<Publisher.Notice>()

        assertFailsWith<PublishException> {
            publisher(variantProject(), failing)
                .publish("worker_dark", variant, folder, base = base, onNotice = told::add)
        }

        assertEquals(listOf<Publisher.Notice>(Publisher.Notice.Skipped(listOf("idle_SOUTH"))), told)
    }

    private fun variantProject(): Project {
        val root = project.root
        root.resolve("palette").createDirectories()
        root.resolve("palette/p.hex").writeText("#000000\n#c81e1e\n#ffffff\n#0a14c8\n")
        root.resolve("palette/ramps.json").writeText(
            """{ "ramps": [{ "name": "skin", "colors": ["#c81e1e"] }, { "name": "dark", "colors": ["#0a14c8"] }] }""",
        )
        return Project(root, project.config.copy(palette = "palette/p.hex"))
    }

    private fun handoff(clip: Clip, durations: List<Int>, paintedFrames: Int = durations.size) =
        writeHandoff(folder, project.config.canvas, clip, durations, paintedFrames)

    private fun publisher(of: Project = project, running: ProcessRunner = runner) =
        Publisher(of, ProfileRepository(tempRoot.resolve("library"), "faultory"), running)
}
