package com.roto.core.export

import com.roto.core.publish.ManifestFrame
import java.math.BigDecimal
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GodotFramesWriterTest {

    private fun animation(
        name: String,
        vararg frames: Pair<String, Int>,
        loop: Boolean = true,
        chosenSpeed: Int? = null,
    ) = GodotAnimation(name, loop, frames.map { ManifestFrame(it.first, it.second) }, chosenSpeed)

    @Test
    fun `equal durations give one frame of time each`() {
        val text = GodotFramesWriter.write(
            listOf(animation("walk_down", "art/hero/000.png" to 100, "art/hero/001.png" to 100)),
            resRoot = "",
        )

        assertEquals(
            """
            [gd_resource type="SpriteFrames" load_steps=3 format=3]

            [ext_resource type="Texture2D" path="res://art/hero/000.png" id="1_0"]
            [ext_resource type="Texture2D" path="res://art/hero/001.png" id="2_0"]

            [resource]
            animations = [{
            "frames": [{ "duration": 1.0, "texture": ExtResource("1_0") }, { "duration": 1.0, "texture": ExtResource("2_0") }],
            "loop": true,
            "name": &"walk_down",
            "speed": 10.0
            }]

            """.trimIndent(),
            text,
        )
    }

    @Test
    fun `unequal durations, a non-whole speed and a repeated file`() {
        val text = GodotFramesWriter.write(
            listOf(
                animation("idle_down", "b.png" to 100, "a.png" to 250),
                animation("walk_down", "a.png" to 33, "c.png" to 66, "a.png" to 33, loop = false),
            ),
            resRoot = "",
        )

        assertEquals(
            """
            [gd_resource type="SpriteFrames" load_steps=4 format=3]

            [ext_resource type="Texture2D" path="res://b.png" id="1_0"]
            [ext_resource type="Texture2D" path="res://a.png" id="2_0"]
            [ext_resource type="Texture2D" path="res://c.png" id="3_0"]

            [resource]
            animations = [{
            "frames": [{ "duration": 2.0, "texture": ExtResource("1_0") }, { "duration": 5.0, "texture": ExtResource("2_0") }],
            "loop": true,
            "name": &"idle_down",
            "speed": 20.0
            }, {
            "frames": [{ "duration": 0.99, "texture": ExtResource("2_0") }, { "duration": 1.98, "texture": ExtResource("3_0") }, { "duration": 0.99, "texture": ExtResource("2_0") }],
            "loop": false,
            "name": &"walk_down",
            "speed": 30.0
            }]

            """.trimIndent(),
            text,
        )
    }

    @Test
    fun `duration over speed is exactly the milliseconds of each frame`() {
        val durations = listOf(1, 7, 33, 34, 1001, 123_457)
        listOf(null, 1, 3, 7, 999, 100_000).forEach { chosen ->
            val frames = durations.mapIndexed { index, ms -> "$index.png" to ms }.toTypedArray()
            val text = GodotFramesWriter.write(listOf(animation("a", *frames, chosenSpeed = chosen)), "")

            val speed = BigDecimal(Regex("\"speed\": ([0-9.]+)").find(text)!!.groupValues[1])
            val written = Regex("\"duration\": ([0-9.]+)").findAll(text).map { BigDecimal(it.groupValues[1]) }
            assertEquals(
                durations.map { 0 },
                written.zip(durations.asSequence()) { units, ms ->
                    (units * BigDecimal(1000)).compareTo(speed * BigDecimal(ms))
                }.toList(),
            )
        }
    }

    @Test
    fun `large and small values are written in plain notation`() {
        val text = GodotFramesWriter.write(
            listOf(animation("a", "a.png" to 1, "b.png" to 10_000, chosenSpeed = 1000)),
            "",
        )
        assertContains(text, "\"speed\": 1000.0")
        assertContains(text, "\"duration\": 10000.0")
        assertContains(
            GodotFramesWriter.write(listOf(animation("a", "a.png" to 1, "b.png" to 3, chosenSpeed = 1)), ""),
            "\"speed\": 1000.0",
        )
        assertContains(
            GodotFramesWriter.write(listOf(animation("a", "a.png" to 3, chosenSpeed = 1)), ""),
            "\"duration\": 0.003,",
        )
    }

    @Test
    fun `output does not depend on the default locale`() {
        val animations = listOf(animation("walk_idle", "I/000.png" to 33, "I/001.png" to 1221))
        val expected = GodotFramesWriter.write(animations, "")
        val previous = Locale.getDefault()
        try {
            listOf("de-DE", "tr-TR", "ar-EG").forEach { tag ->
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals(expected, GodotFramesWriter.write(animations, ""), tag)
            }
        } finally {
            Locale.setDefault(previous)
        }
        assertContains(expected, "\"duration\": 36.63,")
    }

    @Test
    fun `the Godot project folder is removed from the start of each path`() {
        val text = GodotFramesWriter.write(
            listOf(animation("a", "game/godot/art/000.png" to 100)),
            resRoot = "game/godot",
        )

        assertContains(text, "path=\"res://art/000.png\"")
    }

    @Test
    fun `a frame outside the Godot project folder is refused`() {
        listOf("art/000.png", "game-two/000.png", "Game/000.png", "game").forEach { file ->
            val error = assertFailsWith<IllegalArgumentException>(file) {
                GodotFramesWriter.write(listOf(animation("a", file to 100)), "game")
            }
            assertContains(error.message.orEmpty(), file)
            assertContains(error.message.orEmpty(), "'game'")
        }
    }

    @Test
    fun `resRoot is a relative path or empty`() {
        listOf("/game", "game/", "../game", "game\\godot", ".", "res://game").forEach { resRoot ->
            val error = assertFailsWith<IllegalArgumentException>(resRoot) {
                GodotFramesWriter.write(listOf(animation("a", "game/000.png" to 100)), resRoot)
            }
            assertContains(error.message.orEmpty(), "resRoot")
        }
    }

    @Test
    fun `animations must exist, be named safely and differ`() {
        assertFailsWith<IllegalArgumentException> { GodotFramesWriter.write(emptyList(), "") }
        assertFailsWith<IllegalArgumentException> { animation("a\"b", "a.png" to 1) }
        assertFailsWith<IllegalArgumentException> { animation("a") }
        assertFailsWith<IllegalArgumentException> {
            GodotFramesWriter.write(listOf(animation("a", "a.png" to 1), animation("a", "b.png" to 1)), "")
        }
    }
}
