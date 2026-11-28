package com.roto.app.help

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import com.roto.app.Size
import com.roto.app.Space

private const val TOOLTIP_DELAY_MS = 700
private val TOOLTIP_OFFSET = DpOffset(Size.none, Size.tooltipOffset)

/** The help the window shows tooltips from. */
val LocalHelp = compositionLocalOf { HelpLibrary.bundled() }

/**
 * [content] with the help for [control] as its tooltip (none when [control] is null), shown when the
 * pointer rests on it. The text is the first sentence of the control's row in its page, so the page is the one place it is written.
 * A [disabledReason], given only while the control is disabled, is a second line saying why. The model
 * writes it beside the rule that disables the control.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Helped(control: HelpControl?, disabledReason: String? = null, content: @Composable () -> Unit) {
    val text = listOfNotNull(control?.let(LocalHelp.current::tooltip), disabledReason)
        .joinToString("\n")
        .ifEmpty { null }
    if (text == null) {
        content()
        return
    }
    TooltipArea(
        tooltip = {
            Surface(shape = MaterialTheme.shapes.small, shadowElevation = Space.xs) {
                Text(
                    text,
                    Modifier.widthIn(max = Size.sidePanel).padding(Space.s),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        delayMillis = TOOLTIP_DELAY_MS,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = TOOLTIP_OFFSET),
        content = content,
    )
}
