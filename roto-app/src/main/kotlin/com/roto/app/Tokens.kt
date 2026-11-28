package com.roto.app

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The spacing scale: every gap, padding and spacer on a screen is one of these. */
internal object Space {
    /** Extra small: 4 dp. */
    val xs: Dp = 4.dp

    /** Small: 8 dp. */
    val s: Dp = 8.dp

    /** Medium: 12 dp. */
    val m: Dp = 12.dp

    /** Large: 16 dp. */
    val l: Dp = 16.dp

    /** Extra large: 24 dp. */
    val xl: Dp = 24.dp
}

/** Named sizes of pictures and panels, the `dp` values that are not spacing. */
internal object Size {
    /** Width of a screen's side panel: 280 dp. */
    val sidePanel: Dp = 280.dp
}
