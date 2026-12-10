package com.roto.core.export

import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseSprite
import com.roto.core.image.Argb
import com.roto.core.image.Raster
import com.roto.core.palette.Palette
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AseEncoderTest {

    private val black = Argb.of(0, 0, 0)
    private val red = Argb.of(200, 30, 30)
    private val palette = Palette(listOf(black, red))
    private val green = Argb.of(20, 180, 40)
    private val halfGreen = Argb.of(20, 180, 40, 128)
    private val still = AnimationOptions(AnimationFormat.ASE, scale = 1)

    private fun frames(vararg images: Raster) =
        ExportFrames("walk_EAST", loop = true, images.map { ExportFrame(it, 100) })

    private fun decode(bytes: ByteArray): AseSprite = AseCodec.read(bytes.inputStream())

    @Test
    fun `the palette is transparent, then the project palette, then the colours it lacks in order met`() {
        val image = Raster.of(3, 1) { x, _ -> listOf(Argb.TRANSPARENT, halfGreen, red)[x] }
        val next = Raster.of(3, 1) { x, _ -> listOf(green, red, halfGreen)[x] }

        val sprite = decode(AseEncoder(palette).encode(frames(image, next), still))

        assertEquals(listOf(Argb.TRANSPARENT, black, red, halfGreen, green), sprite.palette)
        assertEquals(0, sprite.transparentIndex)
        assertEquals(listOf(0, 3, 2), (0 until 3).map { sprite.frames[0].cels.single().image[it, 0] })
        assertEquals(listOf(4, 2, 3), (0 until 3).map { sprite.frames[1].cels.single().image[it, 0] })
    }

    @Test
    fun `scale and background apply as for every format`() {
        val image = Raster.of(2, 1) { x, _ -> if (x == 0) red else Argb.TRANSPARENT }

        val sprite = decode(AseEncoder(palette).encode(frames(image), AnimationOptions(AnimationFormat.ASE, 2, black)))

        assertEquals(4 to 2, sprite.width to sprite.height)
        val cel = sprite.frames.single().cels.single().image
        assertEquals(listOf(2, 2, 1, 1), (0 until 4).map { cel[it, 1] })
    }

    @Test
    fun `the same frames give the same bytes`() {
        val image = Raster.of(4, 4) { x, y -> if ((x + y) % 2 == 0) green else red }

        assertContentEquals(
            AseEncoder(palette).encode(frames(image), still),
            AseEncoder(palette).encode(frames(image), still),
        )
    }

    @Test
    fun `more colours than an ase palette holds are refused by name`() {
        val image = Raster.of(16, 16) { x, y -> Argb.of(x * 16, y * 16, 77) }

        val refused = assertFailsWith<IllegalArgumentException> { AseEncoder(palette).encode(frames(image), still) }

        assertContains(refused.message.orEmpty(), "walk_EAST needs more than 256 colours for an .ase file")
    }
}
