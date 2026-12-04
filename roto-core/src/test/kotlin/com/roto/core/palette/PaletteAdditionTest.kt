package com.roto.core.palette

import com.roto.core.image.Argb
import com.roto.core.project.Project
import com.roto.core.project.ProjectConfigCodec
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PaletteAdditionTest {

    private val black = Argb.of(0, 0, 0)
    private val red = Argb.of(255, 0, 77)

    private lateinit var tempRoot: Path

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-palette-add")
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `a new colour is appended to a hex palette, the others keeping their order`() {
        val project = project("palette.hex", "#ffffff\n#000000\n")

        assertNull(PaletteAddition.unavailableReason(project, red))
        val added = PaletteAddition.add(project, red)

        assertEquals(listOf(Argb.of(255, 255, 255), black, red), added.colors)
        assertEquals("#ffffff\n#000000\n#ff004d\n", project.paletteFile.readText())
    }

    @Test
    fun `a full palette reports a reason and is not written`() {
        val text = (0 until Palette.MAX_COLORS).joinToString("") { HexColor.format(Argb.of(it, 0, 0)) + "\r\n" }

        assertRefused(project("palette.hex", text), red, "${Palette.MAX_COLORS}")
    }

    @Test
    fun `a palette one short of full takes one more`() {
        val text = (1 until Palette.MAX_COLORS).joinToString("") { HexColor.format(Argb.of(it, 0, 0)) + "\n" }

        assertEquals(Palette.MAX_COLORS, PaletteAddition.add(project("palette.hex", text), red).colors.size)
    }

    @Test
    fun `a gpl palette reports a reason and is not written`() {
        assertRefused(project("palette.gpl", "GIMP Palette\n0 0 0\n"), red, ".hex")
    }

    @Test
    fun `a colour already there reports a reason and is not written`() {
        assertRefused(project("palette.hex", "000000\n"), black, "#000000")
    }

    private fun assertRefused(project: Project, colour: Int, mention: String) {
        val before = project.paletteFile.readText()

        val reason = checkNotNull(PaletteAddition.unavailableReason(project, colour))
        val failure = assertFailsWith<IllegalArgumentException> { PaletteAddition.add(project, colour) }

        assertContains(reason, mention)
        assertEquals(reason, failure.message)
        assertEquals(before, project.paletteFile.readText())
    }

    private fun project(paletteName: String, text: String): Project {
        val sample = javaClass.getResourceAsStream("/project/roto.json")!!.use { ProjectConfigCodec.read(it) }
        val config = sample.copy(palette = "art/$paletteName")
        val project = Project(tempRoot, config)
        project.paletteFile.parent.createDirectories()
        project.paletteFile.writeText(text)
        return project
    }
}
