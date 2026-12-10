package com.roto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import com.roto.core.export.AnimationFormat
import com.roto.core.image.NearestScale
import com.roto.core.palette.HexColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private const val TRANSPARENT_NAME = "Transparent"

/**
 * The button labelled [label] that opens the export dialog of [model]'s clip or model, described by
 * [help], and the dialog while it is open.
 */
@Composable
internal fun ExportAction(
    model: ExportModel,
    label: String = "Export animation…",
    help: HelpControl = HelpControl.EXPORT_OPEN,
) {
    var open by remember(model) { mutableStateOf(false) }
    // Outside the dialog, so closing it does not cancel an export that is being written.
    val scope = rememberCoroutineScope()
    Helped(help, model.blocked) {
        OutlinedAction(label, { open = true }, enabled = model.blocked == null)
    }
    if (open) ExportDialog(model, scope) { open = false }
}

/** The options of one animated export, the button that writes it and what came of that. */
@Composable
private fun ExportDialog(model: ExportModel, scope: CoroutineScope, onClose: () -> Unit) {
    // The art may have been saved in the editor since the clip was last read.
    LaunchedEffect(model) { model.refresh() }
    val export: () -> Unit = { scope.launch { model.export() } }
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.confirmsOnEnter(export),
        title = { Text("Export animation") },
        text = {
            Column(
                Modifier.width(Size.exportDialog).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                ExportOptions(model, scope)
                ExportNotes(model)
                ExportRun(model, scope, export)
            }
        },
        confirmButton = {
            Helped(HelpControl.EXPORT_CLOSE) { TextAction("Close", onClose) }
        },
    )
}

@Composable
private fun ExportOptions(model: ExportModel, scope: CoroutineScope) {
    Choice(
        "Format",
        model.format.name,
        AnimationFormat.entries.map { it.name },
        help = HelpControl.EXPORT_FORMAT,
        unavailable = model.unavailableFormats.mapKeys { it.key.name },
    ) { model.chooseFormat(AnimationFormat.valueOf(it)) }
    model.formatNote?.let { Hint(it) }
    Radius("Scale", model.scale, NearestScale.MAX_FACTOR, NearestScale.MIN_FACTOR, HelpControl.EXPORT_SCALE) {
        // The slider reports every movement; only a new step is worth remembering.
        if (it != model.scale) model.chooseScale(it)
    }
    val colours = model.paletteColours.associateBy { HexColor.format(it) }
    Choice(
        "Background",
        model.background?.let(HexColor::format) ?: TRANSPARENT_NAME,
        listOf(TRANSPARENT_NAME) + colours.keys,
        help = HelpControl.EXPORT_BACKGROUND,
    ) { choice -> scope.launch { model.chooseBackground(colours[choice]) } }
    val problem = model.colourProblem
    Helped(HelpControl.EXPORT_COLOUR) {
        OutlinedTextField(
            value = model.colourText,
            // Undispatched, so the field has its new text before the next key.
            onValueChange = { scope.launch(start = CoroutineStart.UNDISPATCHED) { model.typeBackground(it) } },
            singleLine = true,
            isError = problem != null,
            label = { Text("Background colour") },
            placeholder = { Text("#rrggbb") },
        )
    }
    problem?.let { SelectableMessage(it) }
    model.offer?.let { PaletteOfferRow(model, it, scope) }
}

@Composable
private fun PaletteOfferRow(model: ExportModel, offer: PaletteOffer, scope: CoroutineScope) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Hint("Not in the palette: exports as ${HexColor.format(offer.mapping.used)}")
        Helped(HelpControl.EXPORT_ADD_COLOUR, offer.unavailable) {
            OutlinedAction(
                "Add to palette",
                { scope.launch { model.addToPalette() } },
                enabled = offer.unavailable == null,
            )
        }
    }
}

@Composable
private fun ExportNotes(model: ExportModel) {
    model.paintedLine?.let { Hint(it) }
    model.shortFrameWarning?.let { Hint(it) }
}

/** The forward button, with the running line, the result or the failure beside it. */
@Composable
private fun ExportRun(model: ExportModel, scope: CoroutineScope, export: () -> Unit) {
    val result = model.result
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Helped(HelpControl.EXPORT_RUN, model.exportBlocked) {
            PrimaryButton("Export", export, enabled = model.exportBlocked == null)
        }
        val message = model.message
        when {
            message != null -> SelectableMessage(message, Modifier.weight(1f))
            model.running -> Hint("Working…")
            result != null -> Hint("Exported ${result.fileName}")
        }
    }
    if (result != null) {
        Helped(HelpControl.EXPORT_SHOW) {
            TextAction(model.revealLabel, { scope.launch { model.showInFolder() } })
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
