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

    /** Width of the home window's profile list: 300 dp. */
    val profileList: Dp = 300.dp

    /** Width of a model preview card: 152 dp. */
    val modelCard: Dp = 152.dp

    /** Minimum width of the settings window's content: 560 dp. */
    val settings: Dp = 560.dp

    /** Width of a row label in the settings window: 72 dp. */
    val settingsLabel: Dp = 72.dp

    /** Width of a number field: 120 dp. */
    val numberField: Dp = 120.dp

    /** Thin line or tick: 3 dp. */
    val thin: Dp = 3.dp

    /** Thick marker: 6 dp. */
    val thick: Dp = 6.dp

    /** Width of the draft picture beside the controls: 240 dp. */
    val draftPreview: Dp = 240.dp

    /** Height of the filmstrip at rest: 96 dp. */
    val strip: Dp = 96.dp

    /** Smallest height the filmstrip can be dragged to: 64 dp. */
    val stripMin: Dp = 64.dp

    /** Largest height the filmstrip can be dragged to: 480 dp. */
    val stripMax: Dp = 480.dp

    /** Height and reach of the filmstrip's resize grip: 12 dp. */
    val grip: Dp = 12.dp

    /** Width of the grip's bar: 48 dp. */
    val gripBar: Dp = 48.dp

    /** Corner radius of the grip's bar: 2 dp. */
    val gripRadius: Dp = 2.dp

    /** Height of the flipbook's viewport: 360 dp. */
    val viewport: Dp = 360.dp

    /** Width of a choice field: 160 dp. */
    val choice: Dp = 160.dp

    /** Height of the About dialog's logo: 96 dp. */
    val banner: Dp = 96.dp

    /** Side of an icon: 24 dp. */
    val icon: Dp = 24.dp

    /** No distance: 0 dp. */
    val none: Dp = 0.dp

    /** Hairline border: 1 dp. */
    val hairline: Dp = 1.dp

    /** Vertical padding of a list row: 2 dp. */
    val rowPad: Dp = 2.dp

    /** Height of a scrolling list: 160 dp. */
    val list: Dp = 160.dp

    /** Side of the wizard's canvas preview: 320 dp. */
    val wizardPreview: Dp = 320.dp

    /** Width of the wizard's option column: 200 dp. */
    val wizardColumn: Dp = 200.dp

    /** Width of a coverage grid's row label: 100 dp. */
    val gridLabel: Dp = 100.dp

    /** Width of a coverage grid's cell: 150 dp. */
    val gridCell: Dp = 150.dp

    /** Distance of a tooltip below the cursor: 20 dp. */
    val tooltipOffset: Dp = 20.dp

    /** Width of the export dialog's content: 420 dp. */
    val exportDialog: Dp = 420.dp

    /** Width of the help pane: 420 dp. */
    val helpPane: Dp = 420.dp

    /** Width of a help list's marker: 24 dp. */
    val marker: Dp = 24.dp

    /** Side of a colour swatch: 24 dp. */
    val swatch: Dp = 24.dp

    /** Side of a small colour swatch: 16 dp. */
    val swatchSmall: Dp = 16.dp
}
