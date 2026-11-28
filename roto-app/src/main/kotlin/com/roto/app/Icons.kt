@file:Suppress("MagicNumber") // Path coordinates are drawing data on the icon grid.

package com.roto.app

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped

private const val VIEWPORT = 24f

/**
 * The app's eight icons, drawn in code on a 24 by 24 grid. Only players, pictures and the filmstrip use
 * them, as [IconAction]s; every other button stays text. A new icon needs a new row in the UI
 * guidelines first.
 */
internal object Icons {
    /** A triangle pointing right. */
    val play: ImageVector = icon("Play") {
        moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close()
    }

    /** Two vertical bars. */
    val pause: ImageVector = icon("Pause") {
        moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
        moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
    }

    /** A bar and a triangle pointing left. */
    val stepBack: ImageVector = icon("Step back") {
        moveTo(6f, 5f); lineTo(8.5f, 5f); lineTo(8.5f, 19f); lineTo(6f, 19f); close()
        moveTo(18f, 5f); lineTo(10f, 12f); lineTo(18f, 19f); close()
    }

    /** A triangle pointing right and a bar. */
    val stepForward: ImageVector = icon("Step forward") {
        moveTo(15.5f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(15.5f, 19f); close()
        moveTo(6f, 5f); lineTo(14f, 12f); lineTo(6f, 19f); close()
    }

    /** A magnifier with a plus. */
    val zoomIn: ImageVector = icon("Zoom in") {
        magnifier()
        bar()
        moveTo(8.75f, 6.5f); lineTo(10.25f, 6.5f); lineTo(10.25f, 12.5f); lineTo(8.75f, 12.5f); close()
    }

    /** A magnifier with a minus. */
    val zoomOut: ImageVector = icon("Zoom out") {
        magnifier()
        bar()
    }

    /** Four corner brackets: fit the whole picture. */
    val fit: ImageVector = icon("Fit") {
        moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 6f); lineTo(6f, 6f); lineTo(6f, 10f); lineTo(4f, 10f); close()
        moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(18f, 10f); lineTo(18f, 6f); lineTo(14f, 6f); close()
        moveTo(4f, 14f); lineTo(6f, 14f); lineTo(6f, 18f); lineTo(10f, 18f); lineTo(10f, 20f); lineTo(4f, 20f); close()
        moveTo(18f, 14f); lineTo(20f, 14f); lineTo(20f, 20f)
        lineTo(14f, 20f); lineTo(14f, 18f); lineTo(18f, 18f); close()
    }

    /** A folder. */
    val folder: ImageVector = icon("Folder") {
        moveTo(3f, 6f); lineTo(10f, 6f); lineTo(12f, 8f); lineTo(21f, 8f); lineTo(21f, 19f); lineTo(3f, 19f); close()
    }
}

/** The ring and handle of a magnifier, as one even-odd path, so the sign the caller adds is cut out. */
private fun PathBuilder.magnifier() {
    moveTo(9.5f, 3f)
    arcToRelative(6.5f, 6.5f, 0f, true, false, 0f, 13f)
    arcToRelative(6.5f, 6.5f, 0f, true, false, 0f, -13f)
    close()
    moveTo(15f, 14f); lineTo(21f, 20f); lineTo(19.5f, 21.5f); lineTo(13.5f, 15.5f); close()
}

/** The horizontal bar of the zoom icons' sign, cut out of the magnifier. */
private fun PathBuilder.bar() {
    moveTo(6.5f, 8.75f); lineTo(12.5f, 8.75f); lineTo(12.5f, 10.25f); lineTo(6.5f, 10.25f); close()
}

private fun icon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, Size.icon, Size.icon, VIEWPORT, VIEWPORT).path(
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
        pathBuilder = draw,
    ).build()

/**
 * An icon button: [icon] with the help of [help] as its tooltip, which names the key that does the same.
 * [description] is what a screen reader says.
 */
@Composable
internal fun IconAction(
    icon: ImageVector,
    description: String,
    help: HelpControl,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Helped(help) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(icon, description) }
    }
}
