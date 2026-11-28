package com.roto.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ThemeTest {
    private val light = rotoColorScheme(dark = false)
    private val dark = rotoColorScheme(dark = true)

    @Test
    fun `light and dark schemes differ and the light background is lighter`() {
        assertNotEquals(light, dark)
        assertTrue(light.background.luminance() > dark.background.luminance())
    }

    @Test
    fun `neither scheme keeps the Material default purple`() {
        assertNotEquals(Color(0xFF6750A4), light.primary)
        assertNotEquals(Color(0xFFD0BCFF), dark.primary)
    }

    @Test
    fun `surfaces and outlines are low in saturation`() {
        for (scheme in listOf(light, dark)) {
            val neutrals = listOf(
                scheme.background, scheme.surface, scheme.surfaceVariant, scheme.surfaceContainerLowest,
                scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh,
                scheme.surfaceContainerHighest, scheme.outline, scheme.outlineVariant,
            )
            for (colour in neutrals) assertTrue(saturation(colour) < MAX_SATURATION, "$colour is too saturated")
        }
    }

    private fun saturation(colour: Color): Float {
        val max = maxOf(colour.red, colour.green, colour.blue)
        val min = minOf(colour.red, colour.green, colour.blue)
        return if (max == 0f) 0f else (max - min) / max
    }

    private fun Color.luminance(): Float =
        convert(ColorSpaces.Srgb).let { 0.2126f * it.red + 0.7152f * it.green + 0.0722f * it.blue }
}

private const val MAX_SATURATION = 0.15f
