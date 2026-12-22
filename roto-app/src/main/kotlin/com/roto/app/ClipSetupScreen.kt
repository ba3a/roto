package com.roto.app

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import com.roto.core.mask.BrushMode
import com.roto.core.mask.MaskSettings
import com.roto.core.profile.PlateSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val MARKER_WIDTH = Size.thin
private val SELECTED_MARKER_WIDTH = Size.thick
private const val PREVIEW_DELAY_MS = 60L
private const val SAVE_DELAY_MS = 300L
private const val PROPOSAL_DELAY_MS = 800L
private const val MAX_MORPHOLOGY = 8
private const val MAX_THRESHOLD = 0.4f
private const val MIN_THRESHOLD = 0.005f
private const val MAX_BRUSH = 32
private const val THOUSANDTHS = 1000.0
private val STEPS_PER_CYCLE = listOf("1", "2")

/** One clip's setup: the preview and marked filmstrip on the left, plate, mask and brush on the right. */
@Composable
fun ClipSetupScreen(model: ClipSetupModel, pickers: Pickers, onClose: () -> Unit) {
    val state = model.state
    val scope = rememberCoroutineScope()
    val chooseWall: () -> Unit = {
        pickers.photo("Photo of the empty wall")?.let { scope.launch { model.useWallPhoto(it) } }
    }
    LaunchedEffect(model) { model.open() }
    LaunchedEffect(model, state.frameCount, state.frame, state.clip.mask, state.clip.plate) {
        delay(PREVIEW_DELAY_MS)
        model.refresh()
    }
    LaunchedEffect(model, state.frameCount, state.clip.mask, state.clip.plate, state.clip.loop, state.clip.cycle) {
        delay(PROPOSAL_DELAY_MS)
        if (state.frameCount > 0) model.loadProposal()
    }
    LaunchedEffect(model) { model.loadModels() }
    LaunchedEffect(model, state.clip) {
        delay(SAVE_DELAY_MS)
        model.save()
    }
    ScreenFrame(
        state.clip.id,
        exitLabel = "Done",
        onExit = {
            scope.launch {
                model.save()
                onClose()
            }
        },
        exitHelp = HelpControl.SETUP_DONE,
        scrolls = false,
    ) {
        state.message?.let { SelectableMessage(it) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                SetupPreview(model, Modifier.weight(1f).fillMaxWidth())
                if (!state.clip.isStill) MarkerStrip(model)
            }
            SetupPanel(model, chooseWall, Modifier.width(Size.sidePanel).fillMaxHeight())
        }
    }
}

/** The picture, its mask veiled over it, and the brush. */
@Composable
private fun SetupPreview(model: ClipSetupModel, modifier: Modifier) {
    val state = model.state
    val shown = if (state.view == SetupView.PLATE) state.plate else state.picture
    val veil = remember(state.mask, state.view) { state.mask?.takeIf { state.view == SetupView.MASK }?.toVeil() }
    PictureView(shown, model.painting, modifier) { fit -> veil?.let { drawPixels(it, fit) } }
}

/**
 * The clip as a filmstrip, its key-frame markers on top. A press near a marker selects it and shows
 * its frame, and dragging moves it; anywhere else moves the playhead. The last marker is drawn apart,
 * since it ends the last key frame rather than being one.
 */
@Composable
private fun MarkerStrip(model: ClipSetupModel) {
    val state = model.state
    val thumbnails = remember(state.strip) { state.strip?.map { it.toImageBitmap() } ?: emptyList() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(frameLabel(state), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Choice(
            "Steps per cycle",
            state.clip.cycle.repeatsPerCycle.toString(),
            STEPS_PER_CYCLE,
            enabled = state.stepsBlocked == null,
            help = HelpControl.STEPS_PER_CYCLE,
            disabledReason = state.stepsBlocked,
        ) { model.setStepsPerCycle(it.toInt()) }
    }
    Filmstrip(thumbnails, state.frameCount.toLong(), model.markers, SETUP_STRIP) { position ->
        val boundaries = state.keyFrames?.boundaries.orEmpty()
        boundaries.forEachIndexed { index, boundary ->
            val width = if (index == state.marker) SELECTED_MARKER_WIDTH else MARKER_WIDTH
            val colour = if (index == boundaries.lastIndex) Overlay.bounds else Overlay.handle
            drawTick(colour, position(boundary.toLong()), width.toPx())
        }
        drawTick(Overlay.playhead, position(state.frame.toLong()), 2f)
    }
    MarkerActions(model)
}

@Composable
private fun MarkerActions(model: ClipSetupModel) {
    val state = model.state
    val scope = rememberCoroutineScope()
    val keyFrames = state.keyFrames
    val source = when {
        keyFrames == null -> "Finding key frames…"
        state.clip.markers != null -> "Your markers"
        else -> "Proposed from the cycle"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Helped(HelpControl.ADD_MARKER) {
            OutlinedButton(
                onClick = model.markers::add,
                enabled = keyFrames != null && state.frame !in keyFrames.boundaries,
            ) { Text("Add marker") }
        }
        Helped(HelpControl.REMOVE_MARKER) {
            OutlinedButton(
                onClick = model.markers::remove,
                enabled = state.marker != null && keyFrames?.canRemove == true,
            ) { Text("Remove marker") }
        }
        Text(source, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Helped(HelpControl.LOOPS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.clip.loop, onCheckedChange = model::setLoop)
                Text("Loops", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (state.models.isNotEmpty()) {
            Choice(
                label = "Match timing of",
                value = "…",
                options = state.models,
                help = HelpControl.MATCH_TIMING,
            ) { key -> scope.launch { model.matchTiming(key) } }
        }
        Helped(HelpControl.BACK_TO_PROPOSAL) {
            TextButton(onClick = model.markers::useProposal, enabled = state.clip.markers != null) {
                Text("Reset to proposal")
            }
        }
    }
}

/** Where the playhead is, and what the animation shows there. */
private fun frameLabel(state: SetupState): String {
    val position = "Frame ${state.frame + 1} of ${state.frameCount}"
    val keyFrames = state.keyFrames ?: return position
    val shown = keyFrames.keyFrameAt(state.frame) ?: return "$position · after the last key frame"
    val number = "key frame ${shown + 1} of ${keyFrames.frames.size}"
    if (keyFrames.frames[shown] != state.frame) return "$position · not drawn: $number shows here"
    val duration = state.frameRate?.let { ", shown ${keyFrames.durationsMs(it)[shown]} ms" }.orEmpty()
    return "$position · $number$duration"
}

@Composable
private fun SetupPanel(model: ClipSetupModel, onChooseWall: () -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.fillMaxSize().padding(end = Space.m).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            ViewChoice(model)
            HorizontalDivider()
            PlatePanel(model, onChooseWall)
            HorizontalDivider()
            MaskPanel(model)
            HorizontalDivider()
            BrushPanel(model)
        }
        // The brush sits below the fold on a small window, and nothing else would say the panel scrolls.
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun ViewChoice(model: ClipSetupModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        val views = listOf(
            Triple(SetupView.MASK, "Mask", HelpControl.VIEW_MASK),
            Triple(SetupView.FRAME, "Frame", HelpControl.VIEW_FRAME),
            Triple(SetupView.PLATE, "Plate", HelpControl.VIEW_PLATE),
        )
        views.forEach { (view, name, help) ->
            Helped(help) {
                FilterChip(
                    selected = model.state.view == view,
                    onClick = { model.selectView(view) },
                    label = { Text(name) },
                )
            }
        }
    }
}

@Composable
private fun PlatePanel(model: ClipSetupModel, onChooseWall: () -> Unit) {
    val plate = model.state.clip.plate
    Section("Clean plate") {
        if (!model.state.clip.isStill) PlateChoice(model)
        if (plate is PlateSource.Photo) {
            Text(plate.source, style = MaterialTheme.typography.bodyMedium)
            Helped(HelpControl.PLATE_PHOTO) { OutlinedButton(onClick = onChooseWall) { Text("Choose wall photo…") } }
        }
        if (plate is PlateSource.EmptyRange) {
            val end = model.videoDurationMs.toFloat().coerceAtLeast(1f)
            Setting(
                "From ${seconds(plate.range.startMs)}",
                plate.range.startMs.toFloat(),
                0f..end,
                HelpControl.PLATE_FROM,
            ) {
                model.moveEmptyStart(it.roundToLong())
            }
            Setting("To ${seconds(plate.range.endMs)}", plate.range.endMs.toFloat(), 0f..end, HelpControl.PLATE_TO) {
                model.moveEmptyEnd(it.roundToLong())
            }
        }
    }
}

@Composable
private fun PlateChoice(model: ClipSetupModel) {
    val plate = model.state.clip.plate
    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Helped(HelpControl.PLATE_MEDIAN) {
            FilterChip(
                selected = plate == PlateSource.ClipMedian,
                onClick = model::useClipMedian,
                label = { Text("Median of the clip") },
            )
        }
        Helped(HelpControl.PLATE_EMPTY) {
            FilterChip(
                selected = plate is PlateSource.EmptyRange,
                onClick = model::useEmptyRange,
                label = { Text("Empty wall") },
            )
        }
    }
}

@Composable
private fun MaskPanel(model: ClipSetupModel) {
    val mask = model.state.clip.mask
    Section("Mask") {
        Threshold("Keep lightness", mask.lightnessWeight, 0f..1f, HelpControl.MASK_LIGHTNESS) { value ->
            model.changeMask { it.copy(lightnessWeight = value) }
        }
        Threshold("Edge threshold", mask.low, MIN_THRESHOLD..MAX_THRESHOLD, HelpControl.MASK_EDGE) { value ->
            model.changeMask { it.withLow(value) }
        }
        Threshold("Certain threshold", mask.high, MIN_THRESHOLD..MAX_THRESHOLD, HelpControl.MASK_CERTAIN) { value ->
            model.changeMask { it.withHigh(value) }
        }
        Radius("Remove specks", mask.openRadius, MAX_MORPHOLOGY, help = HelpControl.MASK_SPECKS) { value ->
            model.changeMask { it.copy(openRadius = value) }
        }
        Radius("Fill gaps", mask.closeRadius, MAX_MORPHOLOGY, help = HelpControl.MASK_GAPS) { value ->
            model.changeMask { it.copy(closeRadius = value) }
        }
        Helped(HelpControl.MASK_DEFAULTS) {
            TextButton(onClick = { model.changeMask { MaskSettings() } }) { Text("Reset to defaults") }
        }
    }
}

@Composable
private fun BrushPanel(model: ClipSetupModel) {
    val state = model.state
    Section("Brush") {
        if (!state.canBrush) {
            Text(
                "Go to a key frame to fix its mask.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.strandedFixes > 0) {
            Text(
                "${state.strandedFixes} stroke(s) sit on frames no longer drawn; they count again if a marker returns.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            listOf(
                Triple(BrushMode.ADD, "Add", HelpControl.BRUSH_ADD),
                Triple(BrushMode.ERASE, "Erase", HelpControl.BRUSH_ERASE),
            ).forEach { (mode, name, help) ->
                Helped(help) {
                    FilterChip(
                        selected = state.brush.mode == mode,
                        onClick = { model.changeBrush(state.brush.copy(mode = mode)) },
                        label = { Text(name) },
                    )
                }
            }
        }
        Radius("Size", state.brush.radius, MAX_BRUSH, minimum = 1, help = HelpControl.BRUSH_SIZE) {
            model.changeBrush(state.brush.copy(radius = it))
        }
        KeyHandler(KeyAction.Undo, enabled = state.frameFixes.isNotEmpty(), run = model::undoStroke)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Helped(HelpControl.BRUSH_UNDO) {
                OutlinedButton(onClick = model::undoStroke, enabled = state.frameFixes.isNotEmpty()) { Text("Undo") }
            }
            Helped(HelpControl.BRUSH_CLEAR) {
                OutlinedButton(onClick = model::clearFrame, enabled = state.frameFixes.isNotEmpty()) {
                    Text("Clear frame")
                }
            }
        }
    }
}

/** A slider for a fractional setting, in steps of a thousandth so `profile.json` stays readable. */
@Composable
private fun Threshold(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Float>,
    help: HelpControl,
    onChange: (Double) -> Unit,
) {
    val thousandths = (value * THOUSANDTHS).roundToInt()
    Setting("$label: ${thousandths / THOUSANDTHS}", value.toFloat(), range, help) {
        onChange((it * THOUSANDTHS).roundToInt() / THOUSANDTHS)
    }
}

private val SETUP_STRIP =
    StripHelp(HelpControl.SETUP_STRIP_ZOOM_OUT, HelpControl.SETUP_STRIP_ZOOM_IN, HelpControl.SETUP_STRIP_FIT)
