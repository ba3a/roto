package com.roto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import kotlinx.coroutines.launch

/** Files one photo as a still: the photo beside the empty wall it is masked against, and where the clip goes. */
@Composable
fun StillScreen(model: StillModel, pickers: Pickers, onClose: () -> Unit) {
    val state = model.state
    LaunchedEffect(model) { model.load() }
    ScreenFrame(
        model.photo.fileName.toString(),
        exitLabel = "Cancel",
        onExit = onClose,
        exitEnabled = !state.saving,
        exitHelp = HelpControl.STILL_CANCEL,
        scrolls = false,
    ) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Preview(state.picture, "The photo", "Decoding…", Modifier.weight(1f).fillMaxHeight())
            val note = "Choose a photo of the empty wall, taken from the same spot."
            Preview(state.wallPicture, "The empty wall", note, Modifier.weight(1f).fillMaxHeight())
        }
        state.message?.let { SelectableMessage(it) }
        model.warning?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
        StillActions(model, pickers, onClose)
    }
}

/** Where the still is filed, the wall it is masked against, and the button that saves it. */
@Composable
private fun StillActions(model: StillModel, pickers: Pickers, onClose: () -> Unit) {
    val state = model.state
    val scope = rememberCoroutineScope()
    val chooseWall: () -> Unit = {
        pickers.photo("Photo of the empty wall")?.let { scope.launch { model.chooseWall(it) } }
    }
    KeyHandler(KeyAction.Open, enabled = !state.saving, run = chooseWall)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Choice("Action", state.action, model.actions, help = HelpControl.STILL_ACTION, onChoose = model::chooseAction)
        Choice("Facing", state.facing, model.facings, help = HelpControl.STILL_FACING, onChoose = model::chooseFacing)
        Spacer(Modifier.weight(1f))
        Helped(HelpControl.STILL_CHOOSE_WALL) {
            OutlinedButton(
                onClick = chooseWall,
                enabled = !state.saving,
            ) { Text("Choose wall photo…") }
        }
        Helped(HelpControl.STILL_ADD) {
            PrimaryButton(
                "Add still",
                onClick = { scope.launch { if (model.save()) onClose() } },
                enabled = state.wall != null && !state.saving,
            )
        }
    }
}
