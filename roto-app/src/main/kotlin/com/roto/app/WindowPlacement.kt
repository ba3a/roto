package com.roto.app

import com.roto.core.settings.WindowSettings

/** The default window width in pixels, used on the first run. */
const val DEFAULT_WINDOW_WIDTH = 1100

/** The default window height in pixels, used on the first run. */
const val DEFAULT_WINDOW_HEIGHT = 720

/**
 * A screen's area in pixels.
 *
 * @property x the left edge
 * @property y the top edge
 * @property width the width, positive
 * @property height the height, positive
 */
data class ScreenBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0) { "screen size must be positive, got ${width}x$height" }
    }

    /** Whether [other] shares at least one pixel with this screen. */
    fun intersects(other: ScreenBounds): Boolean =
        other.x < x + width && x < other.x + other.width && other.y < y + height && y < other.y + other.height
}

/**
 * Where the window opens.
 *
 * @property x the left edge in pixels
 * @property y the top edge in pixels
 * @property width the width in pixels
 * @property height the height in pixels
 * @property maximised whether the window opens maximised
 */
data class Placement(val x: Int, val y: Int, val width: Int, val height: Int, val maximised: Boolean)

/** The rules that place the window on a screen at start: a pure function of the saved state and the screens. */
object WindowPlacement {
    /**
     * The placement for [saved] given the connected [screens]; [primary] is the first screen to use.
     * No saved value gives the default size centred on [primary]. A saved window that touches no screen moves
     * to [primary], centred, and shrinks to fit it when larger.
     */
    fun place(saved: WindowSettings?, screens: List<ScreenBounds>, primary: ScreenBounds): Placement {
        if (saved == null) {
            return centred(DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT, false, primary)
        }
        val bounds = ScreenBounds(saved.x, saved.y, saved.width, saved.height)
        if ((screens + listOf(primary)).any { it.intersects(bounds) }) {
            return Placement(saved.x, saved.y, saved.width, saved.height, saved.maximised)
        }
        return centred(saved.width, saved.height, saved.maximised, primary)
    }

    private fun centred(width: Int, height: Int, maximised: Boolean, screen: ScreenBounds): Placement {
        val w = minOf(width, screen.width)
        val h = minOf(height, screen.height)
        return Placement(screen.x + (screen.width - w) / 2, screen.y + (screen.height - h) / 2, w, h, maximised)
    }
}
