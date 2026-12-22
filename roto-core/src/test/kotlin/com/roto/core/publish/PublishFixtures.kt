package com.roto.core.publish

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseCodec
import com.roto.core.handoff.HandoffFrame
import com.roto.core.handoff.HandoffMerge
import com.roto.core.handoff.HandoffRender
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Palette
import com.roto.core.process.FakeProcessRunner
import com.roto.core.process.ProcessRunner
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.profile.TimeRange
import com.roto.core.project.Canvas
import com.roto.core.project.Project
import com.roto.core.project.sampleConfig
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

internal val publishedRed = Argb.of(200, 30, 30)

private val palette = Palette(listOf(Argb.of(0, 0, 0), publishedRed, Argb.of(255, 255, 255)))

/** A handoff in [folder] for [clip] with [durations], the first [paintedFrames] painted: a red block left of centre. */
internal fun writeHandoff(
    folder: ProfileFolder,
    canvas: Canvas,
    clip: Clip,
    durations: List<Int>,
    paintedFrames: Int = durations.size,
) {
    fun blank() = IndexedRaster(canvas.width, canvas.height)
    val frameRenders = durations.map { HandoffFrame(it, blank(), blank()) }
    val render = HandoffRender(palette, canvas.width, canvas.height, frameRenders)
    val sprite = HandoffMerge.merge(null, render).sprite
    val block = IndexedRaster.of(6, 10) { _, _ -> 2 }
    val frames = sprite.frames.mapIndexed { index, frame ->
        if (index < paintedFrames) frame.copy(cels = frame.cels + AseCel(2, block, x = 2, y = 45)) else frame
    }
    Files.createDirectories(folder.handoffFolder)
    AseCodec.write(sprite.copy(frames = frames), folder.handoffFile(clip))
}

/**
 * A library holding the profile `worker`, painted and ready to publish into a project under [root]:
 * what the tests of the engine files publish.
 */
abstract class EnginePublishTest {

    private lateinit var tempRoot: Path
    protected lateinit var root: Path
    protected lateinit var repository: ProfileRepository
    internal val runner = FakeProcessRunner { FakeProcessRunner.success("synced") }

    protected val walkEast = Clip("walk", "EAST", "IMG_0412.MOV", TimeRange(0, 1_000), mirror = true)
    protected val idleSouth = Clip("idle", "SOUTH", "IMG_0420.MOV", TimeRange(0, 1_000), loop = false)
    protected val profile = Profile(clips = listOf(walkEast, idleSouth))

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-engine-publish")
        root = tempRoot.resolve("game")
        repository = ProfileRepository(tempRoot.resolve("library"), "faultory")
        add("worker", profile)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    protected fun publisher(project: Project, running: ProcessRunner = runner) =
        Publisher(project, repository, running)

    protected fun publish(
        project: Project,
        id: String = "worker",
        of: Profile = profile,
        clips: List<Clip> = of.clips,
        running: ProcessRunner = runner,
    ) = publisher(project, running).publish(id, of, repository.folder(id), clips)

    protected fun add(id: String, of: Profile) {
        repository.create(id)
        repository.save(id, of)
        of.clips.forEach { handoff(id, it, if (it.action == "walk") listOf(120, 80) else listOf(500)) }
    }

    protected fun handoff(id: String, clip: Clip, durations: List<Int>, paintedFrames: Int = durations.size) {
        writeHandoff(repository.folder(id), sampleConfig().canvas, clip, durations, paintedFrames)
    }

    /** Writes a palette with two one-colour ramps, `skin` and `dark`, for a variant to swap; gives its path. */
    protected fun writeSwapPalette(): String {
        root.resolve("palette").createDirectories()
        root.resolve("palette/p.hex").writeText("#000000\n#c81e1e\n#ffffff\n#0a14c8\n")
        root.resolve("palette/ramps.json").writeText(
            """{ "ramps": [{ "name": "skin", "colors": ["#c81e1e"] }, { "name": "dark", "colors": ["#0a14c8"] }] }""",
        )
        return "palette/p.hex"
    }
}
