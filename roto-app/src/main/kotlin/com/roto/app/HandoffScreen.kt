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
import com.roto.core.seed.HalfCycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch


/** What can be done to a listed clip. */
private class HandoffActions(
    val onRender: (Clip) -> Unit,
    val onPaint: (Clip) -> Unit,
    val onMirror: (Clip, Boolean) -> Unit,
    val onWatch: (Clip) -> Unit,
    val onSpeed: (Clip, String) -> Unit,
    val shortcuts: ShortcutActions,
)

/** Seeding a clip, and choosing how it is seeded. */
private class ShortcutActions(
    val onSeed: (Clip) -> Unit,
    val onHalfCycle: (Clip, HalfCycleChoice) -> Unit,
    val onAddPair: (Clip, String, String) -> Unit,
    val onRemovePair: (Clip, Int) -> Unit,
    val onCarryOver: (Clip, Boolean) -> Unit,
)

/**
 * The way out of Roto and back: render the handoffs, paint them in the editor, seed the unpainted frames,
 * publish what is done.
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
        val actions = remember(model, scope) { handoffActions(model, scope) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            items(state.clips, key = { it.clip.id }) { row ->
                val refused = state.refusedSpeed?.takeIf { it.clipId == row.clip.id }?.message
                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    ClipRow(row, state.busy, refused, actions)
                    state.seeded?.takeIf { it.clipId == row.clip.id }?.let { SeedLine(it) }
                    Shortcuts(row.clip, state.ramps, state.busy, actions.shortcuts)
                }
            }
        }
    }
}

/** The row actions of [model], each run in [scope]. */
private fun handoffActions(model: HandoffModel, scope: CoroutineScope) = HandoffActions(
    onRender = { clip -> scope.launch { model.render(listOf(clip)) } },
    onPaint = { clip -> scope.launch { model.paint(clip) } },
    onMirror = { clip, mirror -> scope.launch { model.setMirror(clip, mirror) } },
    onWatch = { clip -> scope.launch { model.watch(clip) } },
    onSpeed = { clip, text -> scope.launch { model.saveGodotSpeed(clip, text) } },
    shortcuts = ShortcutActions(
        onSeed = { clip -> scope.launch { model.seed(clip) } },
        onHalfCycle = { clip, choice -> scope.launch { model.chooseHalfCycle(clip, choice) } },
        onAddPair = { clip, near, far -> scope.launch { model.addPair(clip, near, far) } },
        onRemovePair = { clip, index -> scope.launch { model.removePair(clip, index) } },
        onCarryOver = { clip, carryOver -> scope.launch { model.setCarryOver(clip, carryOver) } },
    ),
)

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
            val seedBlocked = busy ?: row.notSeedable
            Helped(HelpControl.SEED, seedBlocked) {
                OutlinedButton(onClick = { actions.shortcuts.onSeed(clip) }, enabled = seedBlocked == null) {
                    Text("Seed")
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

@Composable
private fun SeedLine(outcome: SeedOutcome) {
    if (outcome.failed) {
        SelectableMessage(outcome.text)
    } else {
        Text(
            outcome.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** How Roto proposes art for the clip's unpainted frames. */
@Composable
private fun Shortcuts(clip: Clip, ramps: List<String>, busy: String?, actions: ShortcutActions) {
    val halfCycle = clip.seed.halfCycle
    Section("Shortcuts") {
        Choice(
            "Half-cycle",
            HalfCycleChoice.entries.first { it.way == halfCycle }.label,
            HalfCycleChoice.entries.map { it.label },
            enabled = busy == null,
            help = HelpControl.HALF_CYCLE,
            disabledReason = busy,
        ) { label -> actions.onHalfCycle(clip, HalfCycleChoice.entries.first { it.label == label }) }
        if (halfCycle == HalfCycle.SWAP) SwapPairs(clip, ramps, busy, actions)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Helped(HelpControl.CARRY_OVER, busy) {
                Checkbox(
                    checked = clip.seed.carryOver,
                    onCheckedChange = { actions.onCarryOver(clip, it) },
                    enabled = busy == null,
                )
            }
            Text("Carry over", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The ramp pairs of a swap, each with a button to remove it, and the two choices that add one. */
@Composable
private fun SwapPairs(
    clip: Clip,
    ramps: List<String>,
    busy: String?,
    actions: ShortcutActions,
) {
    var near by remember(ramps) { mutableStateOf(firstPair(ramps).first) }
    var far by remember(ramps) { mutableStateOf(firstPair(ramps).second) }
    clip.seed.pairs.forEachIndexed { index, pair ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text("Near ${pair.near}, far ${pair.far}", style = MaterialTheme.typography.bodyMedium)
            Helped(HelpControl.REMOVE_PAIR, busy) {
                TextButton(onClick = { actions.onRemovePair(clip, index) }, enabled = busy == null) {
                    Text("Remove pair")
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Choice("Near ramp", near, ramps, busy == null, HelpControl.NEAR_RAMP, busy) { near = it }
        Choice("Far ramp", far, ramps, busy == null, HelpControl.FAR_RAMP, busy) { far = it }
        val blocked = busy ?: pairBlocked(near, far, clip.seed.pairs)
        Helped(HelpControl.ADD_PAIR, blocked) {
            OutlinedButton(onClick = { actions.onAddPair(clip, near, far) }, enabled = blocked == null) {
                Text("Add pair")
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
