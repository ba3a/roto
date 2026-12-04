package com.roto.core.publish

import com.roto.core.process.FakeProcessRunner
import com.roto.core.profile.Profile
import com.roto.core.project.OutputFormat
import com.roto.core.project.Project
import com.roto.core.project.sampleConfig
import com.roto.core.template.PathTemplate
import com.roto.core.variant.RampSwapPair
import com.roto.core.variant.VariantOf
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GodotPublishTest : EnginePublishTest() {

    @Test
    fun `one tres per distinct path holds every published clip in roto json order, before afterPublish`() {
        val project = project("art/{profile}")
        var seenByHook = false
        val hook = FakeProcessRunner {
            seenByHook = root.resolve("art/worker.tres").exists()
            FakeProcessRunner.success("synced")
        }

        val report = publish(project, running = hook)

        assertTrue(seenByHook)
        val file = project.root.resolve("art/worker.tres")
        assertEquals(1, report.files.count { it == file })
        assertEquals(file, report.files.last())
        assertEquals(emptyList(), report.unpublished)
        assertEquals(listOf("idle_SOUTH", "walk_EAST", "walk_WEST"), names(project, "art/worker.tres"))
        val text = file.readText()
        assertContains(text, "path=\"res://raw-art/worker/idle_south/000.png\" id=\"1_0\"")
        assertContains(text, "path=\"res://raw-art/worker/walk_west/001.png\"")
        assertEquals(listOf("false", "true", "true"), values(text, "loop"))
        assertFalse(root.resolve("art/worker.png").exists())
        val first = file.readBytes()
        publish(project)
        assertContentEquals(first, file.readBytes())
    }

    @Test
    fun `a path with every variable gives one tres for each clip`() {
        val project = project("art/{profile}/{action}_{facing}")

        val report = publish(project)

        assertEquals(3, report.files.count { it.toString().endsWith(".tres") })
        assertEquals(listOf("walk_WEST"), names(project, "art/worker/walk_WEST.tres"))
    }

    @Test
    fun `a path without a profile spans profiles, its names prefixed and ordered by profile id`() {
        val project = project("art/all")
        val boss = Profile(clips = listOf(idleSouth))
        add("boss", boss)

        publish(project)
        publish(project, "boss", boss)

        assertEquals(
            listOf("boss_idle_SOUTH", "worker_idle_SOUTH", "worker_walk_EAST", "worker_walk_WEST"),
            names(project, "art/all.tres"),
        )
    }

    @Test
    fun `publishing a subset keeps every animation and warns about finished clips never published`() {
        val project = project("art/{profile}")

        val first = publish(project, clips = listOf(idleSouth))

        assertEquals(listOf("worker/walk_EAST", "worker/walk_WEST"), first.unpublished)
        assertEquals(listOf("idle_SOUTH"), names(project, "art/worker.tres"))

        publish(project)
        val again = publish(project, clips = listOf(idleSouth))

        assertEquals(emptyList(), again.unpublished)
        assertEquals(listOf("idle_SOUTH", "walk_EAST", "walk_WEST"), names(project, "art/worker.tres"))
    }

    @Test
    fun `a speed that is not whole is the clip's stored one, else rounded, and a mirror shares it`() {
        val project = project("art/{profile}")
        val chosen = Profile(clips = listOf(walkEast.copy(godotSpeed = 20), idleSouth))
        repository.save("worker", chosen)
        handoff("worker", walkEast, listOf(70, 140))
        handoff("worker", idleSouth, listOf(300))

        publish(project, of = chosen)

        assertEquals(listOf("3.0", "20.0", "20.0"), values(read(project, "art/worker.tres"), "speed"))

        publish(project)

        assertEquals(listOf("3.0", "14.0", "14.0"), values(read(project, "art/worker.tres"), "speed"))
    }

    @Test
    fun `a stored speed is read from another profile that shares the file, and a variant takes its base's`() {
        val project = Project(root, godotConfig("art/all").copy(palette = writeSwapPalette()))
        val chosen = Profile(clips = listOf(walkEast.copy(godotSpeed = 20)))
        repository.save("worker", chosen)
        handoff("worker", walkEast, listOf(70, 140))
        val variant = Profile(variant = VariantOf("worker", listOf(RampSwapPair("skin", "dark"))))
        repository.create("worker_dark")
        repository.save("worker_dark", variant)
        publish(project, of = chosen)

        publisher(project).publish(
            "worker_dark",
            variant,
            repository.folder("worker_dark"),
            base = BaseProfile(chosen, repository.folder("worker")),
        )

        assertEquals(
            listOf("worker_walk_EAST", "worker_walk_WEST", "worker_dark_walk_EAST", "worker_dark_walk_WEST"),
            names(project, "art/all.tres"),
        )
        assertEquals(List(4) { "20.0" }, values(read(project, "art/all.tres"), "speed"))
    }

    @Test
    fun `res paths start at resRoot, and a frame outside it stops the publish`() {
        publish(project("art/{profile}", resRoot = "raw-art"))
        assertContains(root.resolve("art/worker.tres").readText(), "path=\"res://worker/walk_east/000.png\"")

        val error = assertFailsWith<PublishException> { publish(project("other/{profile}", resRoot = "godot")) }

        assertContains(error.message.orEmpty(), "frames are published")
        assertContains(error.message.orEmpty(), "outside the Godot project folder 'godot'")
        assertFalse(root.resolve("other/worker.tres").exists())
    }

    @Test
    fun `a tres is written beside a sheet, and two entries for one tres are refused`() {
        val godot = OutputFormat.GodotFrames(PathTemplate("art/{profile}"))
        val sheet = OutputFormat.Sheet(PathTemplate("art/{profile}"))
        val both = Project(root, sampleConfig().copy(formats = listOf(sheet, godot)))

        val report = publish(both)

        assertEquals(
            listOf("art/worker.png", "art/worker.json", "art/worker.tres").map { both.root.resolve(it) },
            report.files.takeLast(3),
        )
        val twice = Project(root, sampleConfig().copy(formats = listOf(godot, godot.copy(resRoot = "raw-art"))))
        val error = assertFailsWith<PublishException> { publish(twice) }
        assertContains(error.message.orEmpty(), "would replace")
    }

    private fun godotConfig(path: String, resRoot: String = "") =
        sampleConfig().copy(formats = listOf(OutputFormat.GodotFrames(PathTemplate(path), resRoot)))

    private fun project(path: String, resRoot: String = "") = Project(root, godotConfig(path, resRoot))

    private fun read(project: Project, path: String): String = project.root.resolve(path).readText()

    private fun names(project: Project, path: String): List<String> =
        Regex("\"name\": &\"([^\"]+)\"").findAll(read(project, path)).map { it.groupValues[1] }.toList()

    private fun values(text: String, key: String): List<String> =
        Regex("\"$key\": ([a-z0-9.]+)").findAll(text).map { it.groupValues[1] }.toList()
}
