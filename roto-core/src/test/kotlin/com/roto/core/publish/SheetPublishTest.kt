package com.roto.core.publish

import com.roto.core.export.SheetLayout
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.preset.OutputLayout
import com.roto.core.process.FakeProcessRunner
import com.roto.core.process.ProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.profile.TimeRange
import com.roto.core.project.OutputFormat
import com.roto.core.project.Project
import com.roto.core.project.sampleConfig
import com.roto.core.template.PathTemplate
import com.roto.core.variant.RampSwapPair
import com.roto.core.variant.VariantOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SheetPublishTest {

    private lateinit var tempRoot: Path
    private lateinit var root: Path
    private lateinit var repository: ProfileRepository
    private val runner = FakeProcessRunner { FakeProcessRunner.success("synced") }

    private val walkEast = Clip("walk", "EAST", "IMG_0412.MOV", TimeRange(0, 1_000), mirror = true)
    private val idleSouth = Clip("idle", "SOUTH", "IMG_0420.MOV", TimeRange(0, 1_000), loop = false)
    private val profile = Profile(clips = listOf(walkEast, idleSouth))

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-sheet-publish")
        root = tempRoot.resolve("game")
        repository = ProfileRepository(tempRoot.resolve("library"), "faultory")
        add("worker", profile)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `sheets are written after the frames and before afterPublish, and listed in the report`() {
        val project = project("art/{profile}/{action}_{facing:lower}")
        val sheet = project.root.resolve("art/worker/walk_east.png")
        var seenByHook = false
        val hook = FakeProcessRunner {
            seenByHook = sheet.exists()
            FakeProcessRunner.success("synced")
        }

        val report = publish(project, running = hook)

        assertTrue(seenByHook)
        val expected = listOf("walk_east", "walk_west", "idle_south")
            .flatMap { listOf("art/worker/$it.png", "art/worker/$it.json") }
            .map { project.root.resolve(it) }
        assertEquals(expected, report.files.takeLast(expected.size))
        assertEquals(emptyList(), report.unpublished)
        assertEquals("walk_west.png", meta(project, "art/worker/walk_west.json")["image"]?.jsonPrimitive?.content)
        assertEquals(listOf("walk_WEST"), tags(project, "art/worker/walk_west.json"))
    }

    @Test
    fun `the default sheet publishes beside the frames and manifests of every layout`() {
        for (layout in OutputLayout.entries) {
            val folder = "art/${layout.key}"
            val templates = layout.templates(folder)
            val config = sampleConfig().copy(
                output = templates.output,
                manifest = templates.manifest,
                formats = listOf(OutputLayout.defaultSheet(folder)),
            )

            val report = publish(Project(root, config))

            assertEquals(report.files.distinct(), report.files)
            assertTrue(root.resolve("$folder/worker/walk_WEST_sheet.png").exists())
            assertTrue(root.resolve("$folder/worker/walk_WEST_sheet.json").exists())
        }
    }

    @Test
    fun `a shared path gives one sheet, mirrored clips included, in roto json order`() {
        val project = project("art/{profile}")

        val report = publish(project)

        assertEquals(1, report.files.count { it == project.root.resolve("art/worker.png") })
        assertEquals(listOf("idle_SOUTH", "walk_EAST", "walk_WEST"), tags(project, "art/worker.json"))
        assertContains(project.root.resolve("art/worker.json").readText(), "\"walk_WEST_001.png\"")
        val sheet = PngCodec.read(project.root.resolve("art/worker.png"))
        assertEquals(5 * 40 to 60, sheet.width to sheet.height)
        val west = PngCodec.read(project.root.resolve("raw-art/worker/walk_west/000.png"))
        assertEquals(west, Raster.of(40, 60) { x, y -> sheet[3 * 40 + x, y] })
        val first = report.files.map { it.readBytes() }
        publish(project)
        report.files.zip(first).forEach { (file, bytes) -> assertContentEquals(bytes, file.readBytes()) }
    }

    @Test
    fun `a path without a profile spans profiles, its names prefixed and ordered by profile id`() {
        val project = project("art/atlas")
        val boss = Profile(clips = listOf(idleSouth))
        add("boss", boss)

        publish(project)
        publish(project, "boss", boss)

        assertEquals(
            listOf("boss_idle_SOUTH", "worker_idle_SOUTH", "worker_walk_EAST", "worker_walk_WEST"),
            tags(project, "art/atlas.json"),
        )
        assertContains(project.root.resolve("art/atlas.json").readText(), "\"boss_idle_SOUTH_000.png\"")
    }

    @Test
    fun `publishing a subset keeps earlier animations and warns about finished clips never published`() {
        val project = project("art/{profile}")

        val first = publish(project, clips = listOf(idleSouth))

        assertEquals(listOf("worker/walk_EAST", "worker/walk_WEST"), first.unpublished)
        assertEquals(listOf("idle_SOUTH"), tags(project, "art/worker.json"))

        publish(project)
        val again = publish(project, clips = listOf(idleSouth))

        assertEquals(emptyList(), again.unpublished)
        assertEquals(listOf("idle_SOUTH", "walk_EAST", "walk_WEST"), tags(project, "art/worker.json"))
    }

    @Test
    fun `an unfinished clip is not warned about, nor one that has a sheet of its own`() {
        val own = publish(project("art/{profile}/{action}_{facing}"), clips = listOf(idleSouth))
        assertEquals(emptyList(), own.unpublished)

        handoff("worker", walkEast, listOf(120, 80), paintedFrames = 1)
        assertEquals(emptyList(), publish(project("art/{profile}"), clips = listOf(idleSouth)).unpublished)
    }

    @Test
    fun `a clip whose action roto json no longer lists is left out`() {
        publish(project("art/{profile}"))
        val narrowed = Project(root, sheetConfig("art/{profile}").copy(actions = listOf("idle")))

        publish(narrowed, clips = listOf(idleSouth))

        assertEquals(listOf("idle_SOUTH"), tags(narrowed, "art/worker.json"))
    }

    @Test
    fun `without formats nothing else is written and no other profile is read`() {
        repository.create("broken")
        repository.folder("broken").profileFile.writeText("{")
        val project = Project(root, sampleConfig().copy(formats = emptyList()))

        val report = publish(project)

        assertEquals(8, report.files.size)
        assertEquals(emptyList(), report.unpublished)
        assertFalse(project.root.resolve("art").exists())
    }

    @Test
    fun `another profile that cannot be loaded stops only a sheet it shares`() {
        repository.create("broken")
        repository.folder("broken").profileFile.writeText("{")

        publish(project("art/{profile}"))
        val error = assertFailsWith<PublishException> { publish(project("art/atlas")) }

        assertContains(error.message.orEmpty(), "frames are published")
        assertContains(error.message.orEmpty(), "profile 'broken' cannot be loaded")
        assertFalse(root.resolve("art/atlas.png").exists())
    }

    @Test
    fun `a format file that would replace a published file or another format file is refused`() {
        val onManifest = "raw-art/{profile}/{action}_{facing:lower}/clip"
        val onFrame = "raw-art/{profile}/{action}_{facing:lower}/000"
        for (path in listOf(onManifest, onFrame)) {
            val project = project(path)
            val error = assertFailsWith<PublishException> { publish(project) }
            assertContains(error.message.orEmpty(), "frames are published")
            assertContains(error.message.orEmpty(), "would replace")
        }
        val manifest = root.resolve("raw-art/worker/walk_east/clip.json")
        assertEquals("walk_EAST", ClipManifestCodec.read(manifest).source)
        assertEquals(40, PngCodec.read(root.resolve("raw-art/worker/walk_east/000.png")).width)

        val sheet = OutputFormat.Sheet(PathTemplate("art/{profile}"))
        val twice = Project(root, sampleConfig().copy(formats = listOf(sheet, sheet.copy(layout = SheetLayout.HASH))))
        assertFailsWith<PublishException> { publish(twice) }
        assertFalse(root.resolve("art/worker.png").exists())
        assertEquals(emptyList(), runner.commands)
    }

    @Test
    fun `an earlier published frame that is not canvas size or cannot be read is refused`() {
        val project = project("art/{profile}")
        publish(project)
        val frame = project.root.resolve("raw-art/worker/walk_east/000.png")

        PngCodec.write(Raster(8, 8), frame)
        val wrongSize = assertFailsWith<PublishException> { publish(project, clips = listOf(idleSouth)) }
        assertContains(wrongSize.message.orEmpty(), "8x8")

        frame.writeText("not a png")
        val unreadable = assertFailsWith<PublishException> { publish(project, clips = listOf(idleSouth)) }
        assertContains(unreadable.message.orEmpty(), "cannot be read")
        assertContains(unreadable.message.orEmpty(), "frames are published")
    }

    @Test
    fun `an oversize sheet is refused with its size`() {
        val long = idleSouth.copy(mirror = false)
        handoff("worker", long, List(274) { 100 })
        val project = Project(
            root,
            sampleConfig().copy(formats = listOf(OutputFormat.Sheet(PathTemplate("art/{profile}"), maxWidth = 1))),
        )

        val error = assertFailsWith<PublishException> { publish(project, clips = listOf(long)) }

        assertContains(error.message.orEmpty(), "40x16440")
        assertContains(error.message.orEmpty(), "frames are published")
    }

    @Test
    fun `a variant's sheet holds its base's finished clips under its own id, also in a shared sheet`() {
        root.resolve("palette").createDirectories()
        root.resolve("palette/p.hex").writeText("#000000\n#c81e1e\n#ffffff\n#0a14c8\n")
        root.resolve("palette/ramps.json").writeText(
            """{ "ramps": [{ "name": "skin", "colors": ["#c81e1e"] }, { "name": "dark", "colors": ["#0a14c8"] }] }""",
        )
        val project = Project(root, sheetConfig("art/atlas").copy(palette = "palette/p.hex"))
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        repository.create("worker_dark")
        repository.save("worker_dark", variant)

        publisher(project).publish(
            "worker_dark",
            variant,
            repository.folder("worker_dark"),
            base = BaseProfile(profile, repository.folder("worker")),
        )
        val report = publish(project)

        assertEquals(emptyList(), report.unpublished)
        val expected = listOf("worker", "worker_dark")
            .flatMap { id -> listOf("idle_SOUTH", "walk_EAST", "walk_WEST").map { "${id}_$it" } }
        assertEquals(expected, tags(project, "art/atlas.json"))
    }

    private fun sheetConfig(path: String) =
        sampleConfig().copy(formats = listOf(OutputFormat.Sheet(PathTemplate(path))))

    private fun project(path: String) = Project(root, sheetConfig(path))

    private fun publisher(project: Project, running: ProcessRunner = runner) =
        Publisher(project, repository, running)

    private fun publish(
        project: Project,
        id: String = "worker",
        of: Profile = profile,
        clips: List<Clip> = of.clips,
        running: ProcessRunner = runner,
    ) = publisher(project, running).publish(id, of, repository.folder(id), clips)

    private fun add(id: String, of: Profile) {
        repository.create(id)
        repository.save(id, of)
        of.clips.forEach { handoff(id, it, if (it.action == "walk") listOf(120, 80) else listOf(500)) }
    }

    private fun handoff(id: String, clip: Clip, durations: List<Int>, paintedFrames: Int = durations.size) {
        val folder: ProfileFolder = repository.folder(id)
        writeHandoff(folder, sampleConfig().canvas, clip, durations, paintedFrames)
    }

    private fun meta(project: Project, path: String): JsonObject =
        Json.parseToJsonElement(project.root.resolve(path).readText()).jsonObject.getValue("meta").jsonObject

    private fun tags(project: Project, path: String): List<String> =
        meta(project, path).getValue("frameTags").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
}
