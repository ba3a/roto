package com.roto.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roto.core.export.RotoVersion
import com.roto.core.video.Ffmpeg
import java.awt.Desktop
import java.io.IOException
import java.net.URI

/** A web page the About dialog links to. */
internal enum class AboutLink(val url: String) {
    WEBSITE("https://ba3a.dev/made/roto/"),
    SOURCE("https://github.com/ba3a/roto"),
    ISSUES("https://github.com/ba3a/roto/issues"),
}

/** The system's web browser. */
internal fun interface Browser {
    /** Opens [url], or throws an [IOException] saying why it cannot. */
    fun open(url: String)
}

/** The browser the system opens links with. */
internal object SystemBrowser : Browser {
    override fun open(url: String) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw IOException("No browser to open $url")
        }
        Desktop.getDesktop().browse(URI(url))
    }
}

/** A text file bundled under `about/`. */
private fun bundled(name: String): String =
    checkNotNull(AboutModel::class.java.getResource("/about/$name")) { "about/$name is missing" }.readText()

/**
 * The About dialog's state and actions: plain Kotlin, tested without a window.
 *
 * @property browser what links open in
 */
internal class AboutModel(
    private val browser: Browser = SystemBrowser,
    private val ffmpeg: Ffmpeg = Ffmpeg(),
    private val property: (String) -> String = { System.getProperty(it).orEmpty() },
) {
    /** Whether the dialog is showing. */
    var open by mutableStateOf(false)
        private set

    /** Whether the licence and the libraries are shown. */
    var licenceShown by mutableStateOf(false)
        private set

    /** The first line of `ffmpeg -version`, or that there is none; `null` until [refresh] has asked. */
    var ffmpegVersion by mutableStateOf<String?>(null)
        private set

    /** Why the last link did not open. */
    var message by mutableStateOf<String?>(null)
        private set

    /** The Roto version. */
    val version: String get() = RotoVersion.value

    /** Roto's licence, then the libraries it bundles with theirs. */
    val licence: String by lazy {
        val libraries = ThirdParty.parse(bundled("third-party.txt")).joinToString("\n") { "${it.name}: ${it.licence}" }
        "${bundled("LICENSE").trimEnd()}\n\nBundled libraries\n\n$libraries\n" +
            "Java runtime: GNU General Public License 2.0 with the Classpath Exception"
    }

    /** What a bug report needs to say about this machine. */
    val details: String
        get() = listOf(
            "Roto $version",
            "System: ${property("os.name")} ${property("os.version")} (${property("os.arch")})",
            "Java: ${property("java.version")}",
            ffmpegVersion ?: "ffmpeg: checking…",
        ).joinToString("\n")

    /** Opens the dialog. */
    fun show() {
        licenceShown = false
        message = null
        open = true
    }

    /** Closes the dialog. */
    fun close() {
        open = false
    }

    /** Shows or hides the licence. */
    fun toggleLicence() {
        licenceShown = !licenceShown
    }

    /** Asks `ffmpeg` for its version, off the UI thread. */
    suspend fun refresh() {
        ffmpegVersion = offUiThread({ ffmpegVersion = "ffmpeg: not available. $it" }) { ffmpeg.version }
            ?: ffmpegVersion
    }

    /** Opens [link] in the browser; a failure goes to [message]. */
    suspend fun follow(link: AboutLink) {
        message = null
        offUiThread({ message = it }) { browser.open(link.url) }
    }
}
