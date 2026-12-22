package com.roto.core.profile

import com.roto.core.cycle.CycleAnalysis
import com.roto.core.cycle.KeyFrames
import com.roto.core.seed.HalfCycle
import com.roto.core.seed.SeedSettings
import com.roto.core.zone.Zone
import com.roto.core.zone.ZoneSample
import com.roto.core.zone.ZoneSettings
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileTest {

    private val walkEast = sampleProfile().clips.first()

    @Test
    fun `a clip id joins action and facing`() {
        assertEquals("walk_EAST", walkEast.id)
    }

    @Test
    fun `clips are found by action and facing`() {
        val profile = sampleProfile()

        assertEquals(walkEast, profile.clip("walk", "EAST"))
        assertNull(profile.clip("walk", "WEST"))
        assertNull(profile.clip("carry", "EAST"))
    }

    @Test
    fun `the artist's markers replace the proposal, and must rise`() {
        val proposal = CycleAnalysis(10, 0.9, listOf(2, 12), listOf(2, 7, 12))
        val unmarked = walkEast.copy(markers = null)

        val marked = walkEast.keyFrames { error("Markers need no proposal") }
        assertEquals(KeyFrames(listOf(3, 6, 9, 12, 15, 18, 21, 24, 27)), marked)
        assertEquals(KeyFrames(listOf(2, 7, 12)), unmarked.keyFrames { proposal })
        assertFailsWith<IllegalArgumentException> { walkEast.copy(markers = listOf(4, 4)) }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(markers = listOf(3)) }
    }

    @Test
    fun `a zone must use one of the profile's ramps`() {
        val hair = Zone("hair", ramp = "hair", samples = listOf(ZoneSample(0, 1, 1)))
        val clip = walkEast.copy(zoning = ZoneSettings(listOf(hair)))

        val error = assertFailsWith<IllegalArgumentException> { sampleProfile().copy(clips = listOf(clip)) }

        assertContains(error.message.orEmpty(), "hair")
    }

    @Test
    fun `a still needs a photo of the wall, and a video may do without one`() {
        val still = Clip.still("idle", "EAST", "pose.jpg", "wall.jpg")

        assertTrue(still.isStill)
        assertFalse(walkEast.isStill)
        val error = assertFailsWith<IllegalArgumentException> { still.copy(plate = PlateSource.ClipMedian) }
        assertContains(error.message.orEmpty(), "idle_EAST")
        assertFailsWith<IllegalArgumentException> { walkEast.copy(trim = null) }
    }

    @Test
    fun `an empty profile is valid`() {
        assertEquals(Profile(ramps = emptyList(), scale = null, clips = emptyList()), Profile())
    }

    @Test
    fun `two clips for the same action and facing are rejected, even differing only in case`() {
        val again = walkEast.copy(source = "IMG_0500.MOV")
        val shouted = walkEast.copy(action = "WALK")

        val error = assertFailsWith<IllegalArgumentException> { Profile(clips = listOf(walkEast, again)) }
        assertContains(error.message.orEmpty(), "walk_EAST")
        assertFailsWith<IllegalArgumentException> { Profile(clips = listOf(walkEast, shouted)) }
    }

    @Test
    fun `ramps must be distinct and not blank`() {
        assertFailsWith<IllegalArgumentException> { Profile(ramps = listOf("skin", "skin")) }
        assertFailsWith<IllegalArgumentException> { Profile(ramps = listOf("skin", " ")) }
    }

    @Test
    fun `action and facing must be safe names`() {
        assertFailsWith<IllegalArgumentException> { walkEast.copy(action = "walk/run") }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(facing = "") }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(facing = "NORTH EAST") }
    }

    @Test
    fun `the source must stay inside the sources folder`() {
        assertFailsWith<IllegalArgumentException> { walkEast.copy(source = "../IMG_0412.MOV") }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(source = "/videos/IMG_0412.MOV") }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(source = "C:/videos/IMG_0412.MOV") }
        assertFailsWith<IllegalArgumentException> { walkEast.copy(source = "") }
    }

    @Test
    fun `a time range starts at zero or later and ends after it starts`() {
        assertEquals(3_600, TimeRange(1_200, 4_800).durationMs)
        assertFailsWith<IllegalArgumentException> { TimeRange(-1, 100) }
        assertFailsWith<IllegalArgumentException> { TimeRange(100, 100) }
        assertFailsWith<IllegalArgumentException> { TimeRange(200, 100) }
    }

    @Test
    fun `a new cut or photo keeps the seed settings`() {
        val seeded = Clip("walk", "EAST", "a.mov", TimeRange(0, 10), seed = SeedSettings(HalfCycle.FLIP))

        assertEquals(seeded.seed, seeded.recut("b.mov", TimeRange(0, 20)).seed)
        assertEquals(seeded.seed, seeded.reshot("a.jpg", "wall.jpg").seed)
    }
}
