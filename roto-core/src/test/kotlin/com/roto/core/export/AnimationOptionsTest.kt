package com.roto.core.export

import com.roto.core.image.Argb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnimationOptionsTest {

    @Test
    fun `the defaults are GIF at scale 4 on a transparent background`() {
        val options = AnimationOptions()

        assertEquals(AnimationFormat.GIF, options.format)
        assertEquals(4, options.scale)
        assertNull(options.background)
    }

    @Test
    fun `GIF and APNG are written without ffmpeg`() {
        assertEquals("gif", AnimationFormat.GIF.extension)
        assertFalse(AnimationFormat.GIF.needsFfmpeg)
        assertEquals("png", AnimationFormat.APNG.extension)
        assertFalse(AnimationFormat.APNG.needsFfmpeg)
    }

    @Test
    fun `WebP needs ffmpeg`() {
        assertEquals("webp", AnimationFormat.WEBP.extension)
        assertTrue(AnimationFormat.WEBP.needsFfmpeg)
    }

    @Test
    fun `scale runs from 1 to 16`() {
        AnimationOptions(scale = 1)
        AnimationOptions(scale = 16)
        assertFailsWith<IllegalArgumentException> { AnimationOptions(scale = 0) }
        assertFailsWith<IllegalArgumentException> { AnimationOptions(scale = 17) }
    }

    @Test
    fun `a background must be opaque`() {
        AnimationOptions(background = Argb.of(1, 2, 3))
        assertFailsWith<IllegalArgumentException> { AnimationOptions(background = Argb.of(1, 2, 3, 254)) }
        assertFailsWith<IllegalArgumentException> { AnimationOptions(background = Argb.TRANSPARENT) }
    }
}
