package com.roto.app

import androidx.compose.ui.graphics.vector.ImageVector
import com.roto.app.help.HelpControl
import com.roto.app.help.HelpLibrary
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Locks the icon rule: eight icons, and every icon button's tooltip names the key that does the same. */
class IconsTest {
    private val sources = Path.of("src/main/kotlin/com/roto/app")

    @Test
    fun `the app has exactly eight icons`() {
        val icons = Icons::class.java.declaredFields.filter { it.type == ImageVector::class.java }.map { it.name }
        assertEquals(
            setOf("play", "pause", "stepBack", "stepForward", "zoomIn", "zoomOut", "fit", "folder"),
            icons.toSet(),
        )
        assertEquals(8, icons.size)
    }

    @Test
    fun `every icon button has a help row that names a key or says it has none`() {
        val controls = iconControls()
        assertTrue(controls.size >= ICON_BUTTONS, "icon buttons found: $controls")
        val library = HelpLibrary.bundled()
        controls.forEach { control ->
            val row = library.document(control.page).controls[control.label]
            assertTrue(row != null && KEY_PHRASES.any(row::contains), "${control.name} row: $row")
        }
    }

    /** The help rows of every `IconAction` and `StripHelp` in the sources. */
    private fun iconControls(): Set<HelpControl> {
        val call = Regex("""(?:IconAction|StripHelp)\((?:[^()]|\([^()]*\))*\)""")
        val control = Regex("""HelpControl\.([A-Z_]+)""")
        return Files.walk(sources).use { files ->
            files.filter { it.extension == "kt" }.toList().flatMap { file ->
                call.findAll(file.readText()).flatMap { control.findAll(it.value) }.map { it.groupValues[1] }.toList()
            }
        }.map { HelpControl.valueOf(it) }.toSet()
    }

    private companion object {
        const val ICON_BUTTONS = 14
        val KEY_PHRASES = listOf("It has no key", "with Space", "with Left", "with Right", "Ctrl and mouse wheel")
    }
}
