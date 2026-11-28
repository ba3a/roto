package com.roto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped

/**
 * The skeleton every screen shares: a header row with the [title] on the left and the exit button on
 * the right, then a scrolling [body]; no footer. [exitLabel] is one of the exit verbs of the guide
 * (Done, Cancel, Close) and [onExit] runs when it is pressed; Home has nowhere to go back to and
 * passes neither. [exitEnabled] greys the exit out while work runs and [exitHelp] gives it its tooltip.
 * Esc presses a Cancel or Close exit. A [scrolls] body scrolls; one that fills the window with a picture or a list scrolls nothing itself.
 */
@Composable
internal fun ScreenFrame(
    title: String,
    exitLabel: String?,
    onExit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    exitEnabled: Boolean = true,
    exitHelp: HelpControl? = null,
    scrolls: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    if (exitLabel == "Cancel" || exitLabel == "Close") {
        onExit?.let { exit -> KeyHandler(KeyAction.Cancel, enabled = exitEnabled, run = exit) }
    }
    Column(modifier.fillMaxSize().padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (exitLabel != null && onExit != null) Helped(exitHelp) {
                OutlinedAction(exitLabel, onExit, enabled = exitEnabled)
            }
        }
        val bodyModifier = Modifier.weight(1f).fillMaxWidth()
        if (scrolls) {
            Column(bodyModifier.verticalScroll(rememberScrollState())) { body() }
        } else {
            Column(bodyModifier, verticalArrangement = Arrangement.spacedBy(Space.m)) { body() }
        }
    }
}

/** The one filled button of a view: the way forward, such as Publish, Create, Next or Done. */
@Composable
internal fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier, enabled = enabled) { Text(text) }
}

/** A secondary action: an outlined button. */
@Composable
internal fun OutlinedAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier, enabled = enabled) { Text(text) }
}

/** A tertiary action, such as Cancel, a link or a row action: a text button. */
@Composable
internal fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick, modifier, enabled = enabled) { Text(text) }
}
