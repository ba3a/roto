package com.roto.core.project

import com.roto.core.export.SheetLayout
import com.roto.core.template.PathTemplate
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ProjectConfigCodecTest {

    private lateinit var tempRoot: Path

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-project-config")
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `reads the spec example`() {
        val config = javaClass.getResourceAsStream("/project/roto.json")!!.use { ProjectConfigCodec.read(it) }

        assertEquals(sampleConfig(), config)
    }

    @Test
    fun `reading what was written gives back an equal config`() {
        assertEquals(sampleConfig(), read(encode(sampleConfig())))
    }

    @Test
    fun `round trip through a file`() {
        val file = tempRoot.resolve("game").resolve(ProjectConfigCodec.fileName)

        ProjectConfigCodec.write(sampleConfig(), file)

        assertEquals(sampleConfig(), ProjectConfigCodec.read(file))
    }

    @Test
    fun `writing is byte-stable and keeps the documented field names and shapes`() {
        val text = encode(sampleConfig())

        assertEquals(text, encode(read(text)))
        assertFalse('\r' in text)
        assertEquals('\n', text.last())
        listOf(
            "\"id\"", "\"palette\"", "\"ramps\"", "\"facings\"", "\"mirrorPairs\"", "\"actions\"", "\"canvas\"",
            "\"groundRow\"", "\"output\"", "\"manifest\"", "\"afterPublish\"", "\"formats\"", "\"layout\"",
            "\"maxWidth\"",
        ).forEach { assertContains(text, it) }
        assertContains(text, "\"raw-art/{profile}/{action}_{facing:lower}/{frame:000}.png\"")
        assertContains(text.replace(Regex("\\s"), ""), "\"formats\":[{\"type\":\"sheet\",")
        // A mirror pair is a two-element array, not an object.
        assertContains(text.replace(Regex("\\s"), ""), "\"mirrorPairs\":[[\"EAST\",\"WEST\"]]")
    }

    @Test
    fun `mirrorPairs, afterPublish and formats may be left out`() {
        val config = read(
            """
            {
              "id": "game", "palette": "p.gpl", "ramps": "r.json", "facings": ["SOUTH"], "actions": ["idle"],
              "canvas": { "width": 16, "height": 16, "groundRow": 15 },
              "output": "{profile}/{action}_{facing}/{frame}.png",
              "manifest": "{profile}/{action}_{facing}.json"
            }
            """.trimIndent(),
        )

        assertEquals(emptyList(), config.mirrorPairs)
        assertEquals(emptyList(), config.afterPublish)
        assertEquals(emptyList(), config.formats)
    }

    @Test
    fun `a sheet needs only its path`() {
        val config = read(withFormat("""{ "type": "sheet", "path": "art/all" }"""))

        assertEquals(listOf(OutputFormat.Sheet(PathTemplate("art/all"), SheetLayout.ARRAY, 2048)), config.formats)
    }

    @Test
    fun `godot frames round trip, their resRoot empty unless given`() {
        val plain = read(withFormat("""{ "type": "godot-frames", "path": "art/{profile}" }"""))
        assertEquals(listOf(OutputFormat.GodotFrames(PathTemplate("art/{profile}"), "")), plain.formats)

        val godot = OutputFormat.GodotFrames(PathTemplate("art/all"), "game/art")
        val config = sampleConfig().copy(formats = listOf(godot))
        val text = encode(config)

        assertContains(text.replace(Regex("\\s"), ""), "\"formats\":[{\"type\":\"godot-frames\",")
        assertContains(text, "\"resRoot\": \"game/art\"")
        assertEquals(config, read(text))
    }

    @Test
    fun `a format of an unknown type, with a bad path or width, is a config error`() {
        listOf(
            """{ "type": "atlas", "path": "art/all" }""" to "atlas",
            """{ "path": "art/all" }""" to "discriminator",
            """{ "type": "sheet", "path": "../art/all" }""" to "..",
            """{ "type": "sheet", "path": "/art/all" }""" to "relative",
            """{ "type": "sheet", "path": "C:/art/all" }""" to "':'",
            """{ "type": "sheet", "path": "art/{action}_{frame}" }""" to "{frame}",
            """{ "type": "sheet", "path": "art/all", "maxWidth": 0 }""" to "maxWidth",
            """{ "type": "sheet", "path": "art/all", "maxWidth": -1 }""" to "maxWidth",
            """{ "type": "sheet", "path": "art/all", "layout": "grid" }""" to "grid",
            """{ "type": "godot-frames", "path": "../art/all" }""" to "..",
            """{ "type": "godot-frames", "path": "art/{action}_{frame}" }""" to "{frame}",
            """{ "type": "godot-frames", "path": "art/all", "resRoot": "../game" }""" to "resRoot",
            """{ "type": "godot-frames", "path": "art/all", "resRoot": "/game" }""" to "resRoot",
        ).forEach { (format, reason) ->
            val error = assertFailsWith<ProjectConfigException>(format) { read(withFormat(format)) }
            assertContains(error.message.orEmpty(), reason)
        }
    }

    @Test
    fun `a leading byte order mark is accepted`() {
        assertEquals(sampleConfig(), read(Char(0xFEFF) + encode(sampleConfig())))
    }

    @Test
    fun `unknown keys are rejected rather than ignored`() {
        val text = encode(sampleConfig()).replace("\"palette\"", "\"pallete\"")

        val error = assertFailsWith<ProjectConfigException> { read(text) }
        assertContains(error.message.orEmpty(), "pallete")
    }

    @Test
    fun `an error names the problem without kotlinx's advice or its cut-short input excerpt`() {
        val text = encode(sampleConfig()).replace("\"palette\"", "\"pallete\"")

        val message = assertFailsWith<ProjectConfigException> { read(text) }.message.orEmpty()

        assertFalse("ignoreUnknownKeys" in message)
        assertFalse("JSON input" in message)
    }

    @Test
    fun `missing fields, malformed JSON and invalid values are config errors`() {
        val valid = encode(sampleConfig())

        assertFailsWith<ProjectConfigException> { read(valid.replace(Regex("\"ramps\": \"[^\"]*\","), "")) }
        assertFailsWith<ProjectConfigException> { read(valid.dropLast(3)) }
        assertFailsWith<ProjectConfigException> { read(valid.replace("\"groundRow\": 59", "\"groundRow\": 60")) }
        assertFailsWith<ProjectConfigException> { read(valid.replace("{frame:000}", "{frame:lower}")) }
        assertFailsWith<ProjectConfigException> { read(valid.replace("\"WEST\"\n", "\"WEST\", \"NORTH\"\n")) }
    }

    @Test
    fun `a mirror pair must have exactly two facings`() {
        val pairs = Regex("\"mirrorPairs\": \\[\\s*\\[[^\\]]*\\]\\s*\\]")
        val text = encode(sampleConfig()).replace(pairs, "\"mirrorPairs\": [[\"EAST\"]]")
        check(text != encode(sampleConfig()))

        assertFailsWith<ProjectConfigException> { read(text) }
    }

    @Test
    fun `errors reading a file name the file`() {
        val file = tempRoot.resolve(ProjectConfigCodec.fileName)
        Files.writeString(file, "{}")

        val error = assertFailsWith<ProjectConfigException> { ProjectConfigCodec.read(file) }
        assertContains(error.message.orEmpty(), file.toString())
    }

    private fun withFormat(format: String): String =
        encode(sampleConfig().copy(formats = emptyList())).replace("\"formats\": []", "\"formats\": [$format]")

    private fun read(text: String): ProjectConfig =
        ProjectConfigCodec.read(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))

    private fun encode(config: ProjectConfig): String =
        ByteArrayOutputStream().also { ProjectConfigCodec.write(config, it) }.toString(Charsets.UTF_8)
}
