package com.roto.core.seed

/** The thresholds of the paint shortcuts. */
object SeedRules {

    /** The least mean overlap of the two halves' draft silhouettes, in percent, for a half-cycle seed. */
    const val MIN_OVERLAP_PERCENT = 70

    /** The largest share of a full mismatch, in percent, at which a part's place still counts as found. */
    const val MAX_MISMATCH_PERCENT = 35

    /** How far, in pixels, the window compared for a part reaches past the part's bounding box. */
    const val PART_WINDOW_MARGIN = 2

    /** A part is searched for within the canvas height divided by this, on each axis. */
    const val SEARCH_RADIUS_DIVISOR = 8

    /** A borrowed part is first searched for within the canvas height divided by this, on each axis. */
    const val BORROWED_RADIUS_DIVISOR = 4

    /** The least pixels of a connected region that carry-over keeps. */
    const val MIN_CARRIED_REGION = 8
}
