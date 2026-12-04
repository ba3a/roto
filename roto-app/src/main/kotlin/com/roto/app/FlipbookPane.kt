package com.roto.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as PixelSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import com.roto.core.image.Argb
import com.roto.core.image.Raster
import com.roto.core.palette.HexColor
import com.roto.core.publish.Mirror
import com.roto.core.review.FlipbookFrame
import com.roto.core.review.FlipbookSource
import com.roto.core.review.LintFinding
import com.roto.core.review.SeamDiff

private const val CHECKER_SQUARE = 8f
private const val GHOST_ALPHA = 0.4f
private const val CHECKER_NAME = "Checker"
private const val GREY_NAME = "Mid grey"
private val SEAM_COLOUR = Argb.of(255, 0, 255)
private const val MARK_RADIUS = 3
private const val MARK_STROKE = 2f
private val VIEWPORT_HEIGHT = Size.viewport

/**
 * The player of one clip's handoff: the frame at the zoom the artist chose, a status line saying which
 * layer it shows, and the controls of [model]. [mirrored] says the frames were read flipped, so the model
 * ghost is flipped to match; [mirrorChoice] draws the control that changes it, if the clip has one. The
 * tick comes from the window's frame clock, so the picture follows [model] alone.
 * [onClose] closes the player; without one the pane has no Close button.
 * [onShowFolder] opens the folder of the handoff; without one the pane has no folder button.
 * [export] exports the clip from the header; without one the pane has no export button.
 */
@Composable
internal fun FlipbookPane(
    model: FlipbookModel,
    title: String,
    mirrored: Boolean,
    rampColours: List<Int>,
    onClose: (() -> Unit)?,
    mirrorChoice: (@Composable () -> Unit)? = null,
    onShowFolder: (() -> Unit)? = null,
    export: ExportModel? = null,
) {
    LaunchedEffect(model) {
        while (true) withFrameMillis { model.tick(it) }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            export?.let { ExportAction(it) }
            if (onClose != null) {
                Helped(HelpControl.FLIPBOOK_CLOSE) { TextButton(onClick = onClose) { Text("Close") } }
            }
        }
        when (val load = model.load) {
            FlipbookLoad.Loading -> Text("Reading the handoff…", style = MaterialTheme.typography.bodyMedium)
            is FlipbookLoad.Disabled -> SelectableMessage(load.reason)
            is FlipbookLoad.Ready -> {
                FlipbookControls(model, rampColours, mirrorChoice, onShowFolder)
                FlipbookStatus(model, load)
                FlipbookView(model, mirrored)
            }
        }
    }
}

@Composable
private fun FlipbookControls(
    model: FlipbookModel,
    rampColours: List<Int>,
    mirrorChoice: (@Composable () -> Unit)?,
    onShowFolder: (() -> Unit)?,
) {
    KeyHandler(KeyAction.PlayPause) { if (model.playing) model.pause() else model.play() }
    KeyHandler(KeyAction.Previous) { model.step(-1) }
    KeyHandler(KeyAction.Next) { model.step(1) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        IconAction(
            if (model.playing) Icons.pause else Icons.play,
            if (model.playing) "Pause" else "Play",
            HelpControl.FLIPBOOK_PLAY,
            onClick = { if (model.playing) model.pause() else model.play() },
        )
        IconAction(Icons.stepBack, "Previous frame", HelpControl.FLIPBOOK_PREVIOUS, onClick = { model.step(-1) })
        IconAction(Icons.stepForward, "Next frame", HelpControl.FLIPBOOK_NEXT, onClick = { model.step(1) })
        Choice(
            "Speed",
            "${model.speed} %",
            FLIPBOOK_SPEEDS.map { "$it %" },
            help = HelpControl.FLIPBOOK_SPEED,
        ) { choice -> model.chooseSpeed(choice.removeSuffix(" %").toInt()) }
        IconAction(
            Icons.zoomOut,
            "Zoom out",
            HelpControl.FLIPBOOK_ZOOM_OUT,
            onClick = { model.chooseZoom(model.zoom - 1) },
            enabled = model.zoom > FLIPBOOK_ZOOMS.first,
        )
        Text("${model.zoom}x", style = MaterialTheme.typography.bodyMedium)
        IconAction(
            Icons.zoomIn,
            "Zoom in",
            HelpControl.FLIPBOOK_ZOOM_IN,
            onClick = { model.chooseZoom(model.zoom + 1) },
            enabled = model.zoom < FLIPBOOK_ZOOMS.last,
        )
        IconAction(Icons.fit, "Fit", HelpControl.FLIPBOOK_FIT, onClick = { model.chooseZoom(FLIPBOOK_ZOOMS.first) })
        onShowFolder?.let { IconAction(Icons.folder, "Show handoff folder", HelpControl.FLIPBOOK_FOLDER, onClick = it) }
        val colours = rampColours.distinct().associateBy { HexColor.format(it) }
        Choice(
            "Background",
            backgroundName(model.background),
            listOf(CHECKER_NAME, GREY_NAME) + colours.keys,
            help = HelpControl.FLIPBOOK_BACKGROUND,
        ) { choice ->
            model.chooseBackground(
                when (choice) {
                    CHECKER_NAME -> FlipbookBackground.Checker
                    GREY_NAME -> FlipbookBackground.MidGrey
                    else -> FlipbookBackground.Colour(checkNotNull(colours[choice]))
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Toggle(HelpControl.FLIPBOOK_ONION, "Onion skin", model.onionOn, true) { model.toggleOnion() }
        Toggle(HelpControl.FLIPBOOK_SEAM, "Loop seam", model.seamOn, true) { model.toggleSeam() }
        Toggle(HelpControl.FLIPBOOK_GHOST, "Model ghost", model.ghostOn, model.hasModel) { model.toggleGhost() }
        mirrorChoice?.invoke()
    }
}

@Composable
private fun Toggle(control: HelpControl, label: String, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Helped(control) { Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled) }
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun backgroundName(background: FlipbookBackground): String = when (background) {
    FlipbookBackground.Checker -> CHECKER_NAME
    FlipbookBackground.MidGrey -> GREY_NAME
    is FlipbookBackground.Colour -> HexColor.format(background.argb)
}

@Composable
private fun FlipbookStatus(model: FlipbookModel, load: FlipbookLoad.Ready) {
    val frame = model.frame ?: return
    val seam = model.seam
    val text = buildString {
        append("Frame ${model.index + 1} of ${load.flipbook.frames.size} · ${frame.durationMs} ms · ${badge(frame)}")
        if (model.seamOn) {
            append(if (seam == null) " · one frame, no seam" else " · seam: ${seam.count} px change")
        }
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun badge(frame: FlipbookFrame): String = when (frame.source) {
    FlipbookSource.Art -> "art"
    FlipbookSource.Draft -> "draft"
    FlipbookSource.Reference -> "reference"
}

@Composable
private fun FlipbookView(model: FlipbookModel, mirrored: Boolean) {
    val frame = model.frame ?: return
    val shown = model.onion ?: frame.image
    val ghost = model.ghost
    val seam = model.seam
    val image = remember(shown) { shown.toImageBitmap() }
    val ghostImage = remember(ghost, mirrored) {
        ghost?.let { (if (mirrored) Mirror.flip(it) else it).toImageBitmap() }
    }
    val seamImage = remember(seam) { seam?.toHighlight() }
    val zoom = model.zoom
    Box(
        Modifier.fillMaxWidth().heightIn(max = VIEWPORT_HEIGHT).background(Overlay.pictureBackdrop)
            .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
    ) {
        Canvas(Modifier.size((frame.image.width * zoom).dp, (frame.image.height * zoom).dp)) {
            drawBackground(model.background)
            ghostImage?.let { drawLayer(it, zoom, GHOST_ALPHA) }
            drawLayer(image, zoom, 1f)
            seamImage?.let { drawLayer(it, zoom, 1f) }
            model.marked?.let { drawMark(it, zoom) }
        }
    }
}

/** A box round the pixel [at], [MARK_RADIUS] pixels out, so it shows at any zoom. */
private fun DrawScope.drawMark(at: LintFinding.Pixel, zoom: Int) {
    val side = (2 * MARK_RADIUS + 1) * zoom.toFloat()
    drawRect(
        Overlay.lintMark,
        Offset((at.x - MARK_RADIUS) * zoom.toFloat(), (at.y - MARK_RADIUS) * zoom.toFloat()),
        PixelSize(side, side),
        style = Stroke(MARK_STROKE),
    )
}

private fun DrawScope.drawBackground(background: FlipbookBackground) {
    when (background) {
        FlipbookBackground.MidGrey -> drawRect(Overlay.midGrey)
        is FlipbookBackground.Colour -> drawRect(Color(background.argb))
        FlipbookBackground.Checker -> drawChecker()
    }
}

private fun DrawScope.drawChecker() {
    val columns = (size.width / CHECKER_SQUARE).toInt() + 1
    val rows = (size.height / CHECKER_SQUARE).toInt() + 1
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            val colour = if ((row + column) % 2 == 0) Overlay.checkerLight else Overlay.checkerDark
            val corner = Offset(column * CHECKER_SQUARE, row * CHECKER_SQUARE)
            drawRect(colour, corner, PixelSize(CHECKER_SQUARE, CHECKER_SQUARE))
        }
    }
}

private fun DrawScope.drawLayer(image: ImageBitmap, zoom: Int, alpha: Float) {
    drawImage(
        image,
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(image.width * zoom, image.height * zoom),
        alpha = alpha,
        filterQuality = FilterQuality.None,
    )
}

/** The pixels that change across the seam, opaque magenta on clear. */
private fun SeamDiff.toHighlight(): ImageBitmap =
    Raster.of(mask.width, mask.height) { x, y -> if (mask[x, y]) SEAM_COLOUR else Argb.TRANSPARENT }.toImageBitmap()
