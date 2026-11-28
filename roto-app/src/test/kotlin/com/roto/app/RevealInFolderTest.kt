package com.roto.app

import com.roto.core.process.ProcessResult
import com.roto.core.process.ProcessRunner
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RevealInFolderTest {

    @Test
    fun `the wording follows the operating system`() {
        assertEquals("Show in Explorer", PlatformFolder.of("Windows 10").action)
        assertEquals("Reveal in Finder", PlatformFolder.of("Mac OS X").action)
        assertEquals("Show in file manager", PlatformFolder.of("Linux").action)
        assertEquals("Show in file manager", PlatformFolder.of("FreeBSD").action)
    }

    @Test
    fun `only macOS names are Mac`() {
        assertTrue(Shortcut.isMac("Mac OS X"))
        assertFalse(Shortcut.isMac("Windows 10"))
        assertFalse(Shortcut.isMac("Linux"))
    }

    @Test
    fun `reveal runs the system's file manager on the file`() {
        val file = Path.of("some", "clip.ase")
        val commands = mutableListOf<List<String>>()
        val runner = ProcessRunner { command, _ ->
            commands += command
            ProcessResult(0, ByteArray(0), "")
        }

        RevealInFolder(runner, PlatformFolder.EXPLORER).reveal(file)
        RevealInFolder(runner, PlatformFolder.FINDER).reveal(file)
        RevealInFolder(runner, PlatformFolder.FILE_MANAGER).reveal(file)

        assertEquals(listOf("explorer.exe", "/select,$file"), commands[0])
        assertEquals(listOf("open", "-R", file.toString()), commands[1])
        assertEquals(listOf("xdg-open", file.parent.toString()), commands[2])
    }
}
