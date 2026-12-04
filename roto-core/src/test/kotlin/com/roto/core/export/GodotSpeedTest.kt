package com.roto.core.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GodotSpeedTest {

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
    fun `durations and a choice must be positive`() {
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(emptyList()) }
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(listOf(100, 0)) }
        assertFailsWith<IllegalArgumentException> { GodotSpeed.of(listOf(33), chosen = 0) }
    }
}
