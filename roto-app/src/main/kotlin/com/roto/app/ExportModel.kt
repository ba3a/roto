package com.roto.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.roto.core.export.AnimationExporter
import com.roto.core.export.AnimationFormat
import com.roto.core.export.AnimationOptions
import com.roto.core.export.BackgroundMapping
import com.roto.core.export.ExportSource
import com.roto.core.export.GifEncoder
import com.roto.core.image.NearestScale
import com.roto.core.palette.HexColor
import com.roto.core.palette.PaletteAddition
import com.roto.core.palette.PaletteCodec
import com.roto.core.project.Project
import java.nio.file.Path

/** The export scale the artist last chose, kept across runs. */
interface ExportMemory {
    /** The scale of the last export, or the default until one is chosen. */
    val exportScale: Int

    /** Remembers [scale] as the last export scale chosen. */
    fun rememberExportScale(scale: Int)
}

/**
 * A background outside the project palette: what it is mapped to, and why it cannot be added to the
 * palette instead.
 *
 * @property mapping the colour asked for and the palette colour used for it
 * @property unavailable why the colour cannot be added to the palette, or null when it can
 */
data class PaletteOffer(val mapping: BackgroundMapping, val unavailable: String?)

private const val READING = "Reading the frames"

private const val CHECKING_FFMPEG = "Checking whether ffmpeg can write this format"

private const val ASE_NOTE =
    "Choose scale 1 to edit the frames pixel for pixel. The file does not keep the loop setting"

private const val WEBP_CAVEAT = "WebP bytes depend on ffmpeg: they are the same only for a fixed ffmpeg version"

/** What the frames make of an export, whatever the options. */
private data class ExportFacts(val painted: Int, val total: Int, val shortFrames: Boolean)

/**
 * The export dialog's state: the options of one animated export of a clip or a model, and what [exporter]
 * wrote. [source] reads the clip as the profile stores it now, so a saved retime counts. Call [refresh] when
 * the source may have changed. The scale starts from [memory] and each choice goes back to it. Every rule is
 * `roto-core`'s, and work runs off the UI thread.
 */
class ExportModel(
    private val project: Project,
    private val exporter: AnimationExporter,
    private val source: () -> ExportSource,
    private val memory: ExportMemory,
    private val reveal: RevealInFolder,
) {
    private var missing: String? by mutableStateOf(READING)
    private var facts: ExportFacts? by mutableStateOf(null)

    /** The formats that cannot be chosen, each with why; those needing `ffmpeg` until it has been asked. */
    var unavailableFormats: Map<AnimationFormat, String> by mutableStateOf(
        AnimationFormat.entries.filter { it.needsFfmpeg }.associateWith { CHECKING_FFMPEG },
    )
        private set

    /** What the artist should know about the chosen [format], or null when there is nothing to say. */
    val formatNote: String?
        get() = when (format) {
            AnimationFormat.WEBP -> WEBP_CAVEAT
            AnimationFormat.ASE -> ASE_NOTE
            else -> null
        }

    /** The file format. */
    var format: AnimationFormat by mutableStateOf(AnimationOptions().format)
        private set

    /** The nearest-neighbour scale. */
    var scale: Int by mutableStateOf(memory.exportScale)
        private set

    /** The colour behind the figure, or null to keep transparency. */
    var background: Int? by mutableStateOf(null)
        private set

    /** The [background] as the artist typed or picked it, `#rrggbb`; empty for transparency. */
    var colourText: String by mutableStateOf("")
        private set

    /** Why [colourText] names no colour, or null when it names one or is empty. */
    val colourProblem: String?
        get() = colourText.takeIf { it.isNotEmpty() }
            ?.let { runCatching { HexColor.parse(it) }.exceptionOrNull()?.message }

    /** The project palette's colours, to pick a background from. */
    var paletteColours: List<Int> by mutableStateOf(emptyList())
        private set

    /** What can be done about a [background] outside the palette, or null when there is nothing to say. */
    var offer: PaletteOffer? by mutableStateOf(null)
        private set

    /** Whether an export is being written. */
    var running: Boolean by mutableStateOf(false)
        private set

    /** The file the last export wrote, until an option changes. */
    var result: Path? by mutableStateOf(null)
        private set

    /** The last thing that went wrong, or null. */
    var message: String? by mutableStateOf(null)
        private set

    /** Why the source cannot be exported, or null when it can. */
    val blocked: String? get() = missing

    /** Why an export must wait, or null when it need not: [blocked], a [colourProblem] or one running. */
    val exportBlocked: String?
        get() = blocked ?: colourProblem ?: if (running) "Wait for the running export to finish" else null

    /** How many exported frames are painted, or null when all are or the clip cannot be read. */
    val paintedLine: String?
        get() = facts?.takeIf { it.painted < it.total }
            ?.let { "${it.painted} of ${it.total} frames painted; the rest show the draft" }

    /** The warning about frames too short for a GIF, or null when there is nothing to warn about. */
    val shortFrameWarning: String?
        get() = if (format == AnimationFormat.GIF && facts?.shortFrames == true) {
            "Frames shorter than 20 ms play as 100 ms in most browsers"
        } else {
            null
        }

    /** The label of the action that shows [result] in the system's file manager. */
    val revealLabel: String get() = reveal.label

    /** Reads the source and the palette again. */
    suspend fun refresh() {
        message = null
        // A list, since offUiThread keeps null for a failure and a readable source has no reason.
        val read = offUiThread(::report) { listOfNotNull(exporter.missing(source())) }
        missing = if (read == null) message ?: READING else read.singleOrNull()
        facts = if (missing == null) {
            offUiThread(::report) {
                val content = exporter.read(source())
                ExportFacts(content.painted, content.total, GifEncoder.hasShortFrames(content.frames))
            }
        } else {
            null
        }
        readPalette()
        readOffer()
        probeFormats()
    }

    /** Sets the file format, unless it is one of the [unavailableFormats]. */
    fun chooseFormat(chosen: AnimationFormat) {
        if (chosen in unavailableFormats) return
        changed()
        format = chosen
    }

    /** Sets the scale, kept inside the range an export takes, and remembers it. */
    fun chooseScale(chosen: Int) {
        changed()
        scale = chosen.coerceIn(NearestScale.MIN_FACTOR, NearestScale.MAX_FACTOR)
        memory.rememberExportScale(scale)
    }

    /** Sets the opaque colour behind the figure, or transparency when [colour] is null. */
    suspend fun chooseBackground(colour: Int?) {
        colourText = colour?.let(HexColor::format).orEmpty()
        useBackground(colour)
    }

    /**
     * Takes [text] as typed: a `#rrggbb` colour becomes the [background] and empty text means
     * transparency. Other text leaves the background alone and gives a [colourProblem].
     */
    suspend fun typeBackground(text: String) {
        colourText = text
        if (colourProblem != null) return changed()
        useBackground(text.takeIf { it.isNotEmpty() }?.let { HexColor.parse(it) })
    }

    /** Appends the [background] to the project palette, when the [offer] allows it. */
    suspend fun addToPalette() {
        val colour = offer?.takeIf { it.unavailable == null }?.mapping?.requested ?: return
        message = null
        offUiThread(::report) { PaletteAddition.add(project, colour) } ?: return
        readPalette()
        readOffer()
    }

    /** Writes the source as the options ask; [result] is the file, or [message] says why there is none. */
    suspend fun export() {
        if (exportBlocked != null) return
        changed()
        running = true
        val options = AnimationOptions(format, scale, background)
        result = offUiThread(::report) { exporter.export(source(), options).file }
        running = false
    }

    /** Shows the [result] in the system's file manager. */
    suspend fun showInFolder() {
        val file = result ?: return
        message = null
        offUiThread(::report) { reveal.reveal(file) }
    }

    private suspend fun useBackground(colour: Int?) {
        changed()
        background = colour
        offer = null
        readOffer()
    }

    private suspend fun probeFormats() {
        unavailableFormats = offUiThread(::report) {
            AnimationFormat.entries
                .mapNotNull { format -> exporter.unavailableReason(format)?.let { format to it } }
                .toMap()
        } ?: unavailableFormats
    }

    private suspend fun readPalette() {
        paletteColours = offUiThread(::report) { PaletteCodec.read(project.paletteFile).colors }.orEmpty()
    }

    private suspend fun readOffer() {
        val colour = background
        // A list, since offUiThread keeps null for a failure and a palette colour has no offer.
        val read = colour?.let {
            offUiThread(::report) {
                listOfNotNull(
                    exporter.mapping(it)?.let { mapping ->
                        PaletteOffer(mapping, PaletteAddition.unavailableReason(project, it))
                    },
                )
            }
        }
        // The background may have changed while the palette was read.
        if (background == colour) offer = read?.singleOrNull()
    }

    private fun changed() {
        result = null
        message = null
    }

    private fun report(problem: String?) {
        message = problem
    }
}
