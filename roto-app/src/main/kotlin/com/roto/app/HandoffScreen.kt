package com.roto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import com.roto.core.profile.Clip
import com.roto.core.publish.ArtProgress
import kotlinx.coroutines.launch


/** What can be done to a listed clip. */
private class HandoffActions(
    val onRender: (Clip) -> Unit,
    val onPaint: (Clip) -> Unit,
    val onMirror: (Clip, Boolean) -> Unit,
    val onWatch: (Clip) -> Unit,
    val onSpeed: (Clip, String) -> Unit,
)

/**
 * The way out of Roto and back: render the handoffs, paint them in the editor, publish what is done.
 * The handoffs are read again whenever the window's focus changes, since coming back to it is how an
 * artist returns from saving in their editor.
 */
@Composable
fun HandoffScreen(model: HandoffModel, onClose: () -> Unit) {
    val state = model.state
    val scope = rememberCoroutineScope()
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(model, focused) { model.refresh() }
    ScreenFrame(
        model.profileId,
        exitLabel = "Done",
        onExit = onClose,
        exitHelp = HelpControl.HANDOFF_DONE,
        scrolls = false,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Helped(HelpControl.RENDER_ALL, state.busy) {
                OutlinedButton(onClick = { scope.launch { model.render() } }, enabled = state.busy == null) {
                    Text("Render all")
                }
            }
            Helped(HelpControl.PUBLISH, state.publishBlocked) {
                Button(onClick = { scope.launch { model.publish() } }, enabled = state.publishBlocked == null) {
                    Text("Publish ${state.finished.size} of ${clipCount(state.clips.size)}")
                }
            }
            val status = state.progress ?: state.running ?: state.report
            val message = state.message
            when {
                message != null -> SelectableMessage(message, Modifier.weight(1f, fill = false))
                status != null -> Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.publishedFolder != null && state.running == null) {
                Helped(HelpControl.SHOW_IN_FOLDER) {
                    TextAction("Show in folder", { scope.launch { model.showPublished() } })
                }
            }
        }
        HorizontalDivider()
        if (model.flipbook != null) {
            WatchedClip(model)
            HorizontalDivider()
        }
        val actions = HandoffActions(
            onRender = { clip -> scope.launch { model.render(listOf(clip)) } },
            onPaint = { clip -> scope.launch { model.paint(clip) } },
            onMirror = { clip, mirror -> scope.launch { model.setMirror(clip, mirror) } },
            onWatch = { clip -> scope.launch { model.watch(clip) } },
            onSpeed = { clip, text -> scope.launch { model.saveGodotSpeed(clip, text) } },
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            items(state.clips, key = { it.clip.id }) { row ->
                val refused = state.refusedSpeed?.takeIf { it.clipId == row.clip.id }?.message
                ClipRow(row, state.busy, refused, actions)
            }
        }
    }
}

@Composable
private fun WatchedClip(model: HandoffModel) {
    val player = model.flipbook
    val watched = model.watched
    if (player == null || watched == null) return
    val scope = rememberCoroutineScope()
    val mirrored = model.watchedMirrored
    FlipbookPane(
        player,
        "Flipbook: ${watched.action} · ${watched.facing}",
        mirrored,
        model.rampColours,
        onClose = model::stopWatching,
        onShowFolder = { scope.launch { model.showHandoffFolder() } },
        export = model.exporting,
        mirrorChoice = if (watched.mirror) {
            {
                Helped(HelpControl.FLIPBOOK_MIRRORED) {
                    Checkbox(
                        checked = mirrored,
                        onCheckedChange = { scope.launch { model.watch(watched, it) } },
                    )
                }
                Text("Show mirrored", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            null
        },
    )
    model.lint?.let { LintPanel(it) }
    model.retiming?.let { RetimeSection(it, model.rampColours) { model.saveRetime() } }
}

@Composable
private fun ClipRow(row: HandoffClip, busy: String?, refusedSpeed: String?, actions: HandoffActions) {
    val clip = row.clip
    val rendered = row.art != ArtProgress.NoHandoff
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ClipProgress(row, Modifier.weight(1f))
            Helped(if (rendered) HelpControl.RENDER_AGAIN else HelpControl.RENDER, busy) {
                TextButton(onClick = { actions.onRender(clip) }, enabled = busy == null) {
                    Text(if (rendered) "Render again" else "Render")
                }
            }
            Helped(HelpControl.FLIPBOOK_WATCH, row.notRendered) {
                OutlinedButton(onClick = { actions.onWatch(clip) }, enabled = row.notRendered == null) {
                    Text("Show flipbook")
                }
            }
            Helped(HelpControl.OPEN_IN_EDITOR, busy ?: row.notRendered) {
                OutlinedButton(onClick = { actions.onPaint(clip) }, enabled = busy == null && row.notRendered == null) {
                    Text("Open in editor")
                }
            }
        }
        row.godotSpeed?.let { speed ->
            GodotSpeedRow(speed, busy, refusedSpeed) { actions.onSpeed(clip, it) }
        }
        // A clip already opted in keeps its box even once its pair is filmed, so it can be turned off.
        if (clip.mirror || row.mirrorsInto != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Helped(HelpControl.PUBLISH_MIRRORED, busy) {
                    Checkbox(
                        checked = clip.mirror,
                        onCheckedChange = { actions.onMirror(clip, it) },
                        enabled = busy == null,
                    )
                }
                Text(
                    row.mirrorsInto?.let { "Also publish mirrored as $it" } ?: "Publish mirrored",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The speed a Godot animation of the clip plays at, to change and save; shown only when Roto has to ask. */
@Composable
private fun GodotSpeedRow(speed: Int, busy: String?, refused: String?, onSave: (String) -> Unit) {
    var text by remember(speed) { mutableStateOf(speed.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        NumberField(
            "Godot speed",
            text,
            onChange = { text = it },
            onEnter = { onSave(text) },
            enabled = busy == null,
            help = HelpControl.GODOT_SPEED,
            disabledReason = busy,
            problem = refused,
        )
        Helped(HelpControl.GODOT_SPEED_SAVE, busy) {
            OutlinedButton(onClick = { onSave(text) }, enabled = busy == null) { Text("Save speed") }
        }
    }
}

@Composable
private fun ClipProgress(row: HandoffClip, modifier: Modifier) {
    val colours = MaterialTheme.colorScheme
    Column(modifier) {
        Text("${row.clip.action} · ${row.clip.facing}", style = MaterialTheme.typography.bodyLarge)
        Text(
            describe(row.art),
            style = MaterialTheme.typography.bodySmall,
            color = if (row.art is ArtProgress.Unreadable) colours.error else colours.onSurfaceVariant,
        )
    }
}

private fun describe(art: ArtProgress): String = when (art) {
    ArtProgress.NoHandoff -> "Not rendered yet"
    is ArtProgress.Painted -> "${art.painted} of ${frameCount(art.total)} painted" + if (art.finished) ", ready" else ""
    is ArtProgress.Unreadable -> art.reason
}
