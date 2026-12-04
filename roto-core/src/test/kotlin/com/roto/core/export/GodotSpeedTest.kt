package com.roto.core.export

import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseFrame
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.profile.Clip
import com.roto.core.profile.TimeRange
import com.roto.core.project.OutputFormat
import com.roto.core.publish.Retime
import com.roto.core.template.PathTemplate
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val CLIP = Clip("walk", "EAST", "walk.mov", TimeRange(0, 400))

class GodotSpeedTest {

    private val tempRoot = createTempDirectory("roto-godot-speed")

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    @Test
    fun `a whole speed comes from the greatest common divisor of the durations`() {
        assertTrue(GodotSpeed.isWhole(listOf(100, 100)))
        assertEquals(10, GodotSpeed.of(listOf(100, 100)))
        assertEquals(20, GodotSpeed.of(listOf(100, 150, 250)))
        assertEquals(1, GodotSpeed.of(listOf(1000, 3000)))
    }

    @Test
    fun `a stored choice is ignored while the speed is whole`() {
        assertEquals(10, GodotSpeed.of(listOf(100, 200), chosen = 24))
    }

    @Test
    fun `a speed that is not whole is suggested rounded half up`() {
        assertFalse(GodotSpeed.isWhole(listOf(33, 66)))
        assertEquals(30, GodotSpeed.of(listOf(33, 66)))
        assertEquals(63, GodotSpeed.of(listOf(16)))
        assertEquals(67, GodotSpeed.of(listOf(15)))
        // 1000 / 400 is exactly 2.5.
        assertEquals(3, GodotSpeed.of(listOf(400)))
    }

    @Test
    fun `a suggestion is never below 1`() {
        assertEquals(1, GodotSpeed.of(listOf(3000)))
        assertEquals(1, GodotSpeed.of(listOf(Int.MAX_VALUE)))
    }

    @Test
    fun `a stored choice replaces the suggestion`() {
        assertEquals(24, GodotSpeed.of(listOf(33, 66), chosen = 24))
    }

    @Test
    fun `the artist is asked only by a project with godot frames and only for a speed that is not whole`() {
        val handoff = handoff(33, 66)
        val godot = listOf(OutputFormat.GodotFrames(PathTemplate("art/{profile}")))

        assertEquals(30, GodotSpeed.ask(godot, CLIP, handoff))
        assertEquals(24, GodotSpeed.ask(godot, CLIP.copy(godotSpeed = 24), handoff))
        assertNull(GodotSpeed.ask(listOf(OutputFormat.Sheet(PathTemplate("art/{profile}"))), CLIP, handoff))
        assertNull(GodotSpeed.ask(emptyList(), CLIP, handoff))
        assertNull(GodotSpeed.ask(godot, CLIP.copy(godotSpeed = 24), handoff(100, 200)))
    }

    @Test
    fun `the artist is asked about the durations a publish writes, after the retime`() {
        val godot = listOf(OutputFormat.GodotFrames(PathTemplate("art/{profile}")))

        // 100 ms at 150 % publishes as 67 ms.
        assertEquals(15, GodotSpeed.ask(godot, CLIP.copy(retime = Retime(150)), handoff(100, 100)))
        assertNull(GodotSpeed.ask(godot, CLIP.copy(retime = Retime(keep = listOf(0))), handoff(100, 33)))
    }

    @Test
    fun `a typed speed is a whole number of at least 1`() {
        assertEquals(24, GodotSpeed.parse(" 24 "))
        listOf("0", "-3", "2.5", "fast", "").forEach { text ->
            val refused = assertFailsWith<IllegalArgumentException> { GodotSpeed.parse(text) }
            assertContains(refused.message.orEmpty(), "at least 1")
        }
    }

    private fun handoff(vararg durationsMs: Int): Path {
        val file = createTempDirectory(tempRoot, "handoff").resolve("walk_EAST.ase")
        val frames = durationsMs.map { AseFrame(it, emptyList()) }
        AseCodec.write(AseSprite(1, 1, listOf(0), listOf(AseLayer("art")), frames), file)
        return file
    }

    @Test
    fun `durations and a choice must be positive`() {
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(emptyList()) }
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(listOf(100, 0)) }
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(listOf(33), chosen = 0) }
    }
}
