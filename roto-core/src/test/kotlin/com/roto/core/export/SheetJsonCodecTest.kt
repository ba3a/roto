package com.roto.core.export

import com.roto.core.image.Raster
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class SheetJsonCodecTest {

    private val sheet = SheetPacker.pack(
        listOf(
            SheetAnimation(
                "walk_down",
                "walk_down",
                ExportFrames(
                    "walk_down",
                    loop = true,
                    frames = listOf(ExportFrame(Raster(48, 64), 100), ExportFrame(Raster(48, 64), 120)),
                ),
            ),
        ),
        maxWidth = 48,
    )

    private fun text(json: SheetJson): String =
        ByteArrayOutputStream().also { SheetJsonCodec.write(json, it) }.toString(Charsets.UTF_8)

    private fun cell(y: Int, duration: Int, indent: String): String =
        """
        |"frame": {
        |    "x": 0,
        |    "y": $y,
        |    "w": 48,
        |    "h": 64
        |},
        |"rotated": false,
        |"trimmed": false,
        |"spriteSourceSize": {
        |    "x": 0,
        |    "y": 0,
        |    "w": 48,
        |    "h": 64
        |},
        |"sourceSize": {
        |    "w": 48,
        |    "h": 64
        |},
        |"duration": $duration
        """.trimMargin().prependIndent(indent)

    private val meta: String =
        """
        |    "meta": {
        |        "app": "Roto",
        |        "version": "${RotoVersion.value}",
        |        "image": "walk_down.png",
        |        "format": "RGBA8888",
        |        "size": {
        |            "w": 48,
        |            "h": 128
        |        },
        |        "scale": "1",
        |        "frameTags": [
        |            {
        |                "name": "walk_down",
        |                "from": 0,
        |                "to": 1,
        |                "direction": "forward"
        |            }
        |        ]
        |    }
        """.trimMargin()

    @Test
    fun `the array layout lists the frames in play order`() {
        val indent = " ".repeat(12)
        val expected = listOf(
            "{",
            "    \"frames\": [",
            "        {",
            "$indent\"filename\": \"walk_down_000.png\",",
            cell(0, 100, indent),
            "        },",
            "        {",
            "$indent\"filename\": \"walk_down_001.png\",",
            cell(64, 120, indent),
            "        }",
            "    ],",
            meta,
            "}",
        ).joinToString("\n", postfix = "\n")

        assertEquals(expected, text(SheetJson.of(sheet, "walk_down.png")))
        assertEquals(expected, text(SheetJson.of(sheet, "walk_down.png", SheetLayout.ARRAY)))
    }

    @Test
    fun `the hash layout keys the frames by filename in play order`() {
        val indent = " ".repeat(12)
        val expected = listOf(
            "{",
            "    \"frames\": {",
            "        \"walk_down_000.png\": {",
            cell(0, 100, indent),
            "        },",
            "        \"walk_down_001.png\": {",
            cell(64, 120, indent),
            "        }",
            "    },",
            meta,
            "}",
        ).joinToString("\n", postfix = "\n")

        assertEquals(expected, text(SheetJson.of(sheet, "walk_down.png", SheetLayout.HASH)))
    }

    @Test
    fun `the hash layout keeps play order where it differs from name order`() {
        val frames = ExportFrames("a", loop = false, frames = listOf(ExportFrame(Raster(1, 1), 10)))
        val packed = SheetPacker.pack(listOf(SheetAnimation("b", "b", frames), SheetAnimation("a", "a", frames)), 8)

        val written = text(SheetJson.of(packed, "s.png", SheetLayout.HASH))

        assertEquals(true, written.indexOf("\"b_000.png\"") < written.indexOf("\"a_000.png\""))
    }

    @Test
    fun `meta version is the Gradle project version`() {
        assertEquals(System.getProperty("roto.version"), SheetJson.of(sheet, "walk_down.png").meta.version)
    }
}
