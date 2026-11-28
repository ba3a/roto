package com.roto.app

import com.roto.core.process.ProcessRunner
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** The file manager's name for the artist's system: the word a "show the file" action carries. */
enum class PlatformFolder(val action: String) {
    /** Windows. */
    EXPLORER("Show in Explorer"),

    /** macOS. */
    FINDER("Reveal in Finder"),

    /** Linux and the rest. */
    FILE_MANAGER("Show in file manager");

    companion object {

        /** The folder word for [osName] (the `os.name` property). */
        fun of(osName: String): PlatformFolder = when {
            osName.startsWith("Windows", ignoreCase = true) -> EXPLORER
            Shortcut.isMac(osName) -> FINDER
            else -> FILE_MANAGER
        }

        /** The folder word for this system. */
        fun current(): PlatformFolder = of(System.getProperty("os.name").orEmpty())
    }
}

/** Shows a file or folder in the system's file manager, through [runner]. */
class RevealInFolder(
    private val runner: ProcessRunner,
    private val folder: PlatformFolder = PlatformFolder.current(),
) {

    /** The label of the action on this system. */
    val label: String get() = folder.action

    /** Shows [target]: selected in its folder when it is a file, opened when it is a folder. */
    fun reveal(target: Path) {
        val isFile = !Files.isDirectory(target)
        val command = when (folder) {
            PlatformFolder.EXPLORER -> listOf("explorer.exe", if (isFile) "/select,$target" else target.toString())
            PlatformFolder.FINDER -> listOfNotNull("open", "-R".takeIf { isFile }, target.toString())
            PlatformFolder.FILE_MANAGER -> listOf("xdg-open", (if (isFile) target.parent else target).toString())
        }
        // explorer.exe exits 1 even on success, so only a failure to start is an error.
        val result = runner.run(command, null)
        if (folder != PlatformFolder.EXPLORER && result.exitCode != 0) {
            throw IOException("${command.first()} stopped with exit code ${result.exitCode}")
        }
    }
}
