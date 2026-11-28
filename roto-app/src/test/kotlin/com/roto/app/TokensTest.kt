package com.roto.app

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class TokensTest {
    @Test
    fun `space scale is 4, 8, 12, 16 and 24 dp`() {
        assertEquals(listOf(4.dp, 8.dp, 12.dp, 16.dp, 24.dp), listOf(Space.xs, Space.s, Space.m, Space.l, Space.xl))
    }

    @Test
    fun `side panel is 280 dp`() {
        assertEquals(280.dp, Size.sidePanel)
    }
}
