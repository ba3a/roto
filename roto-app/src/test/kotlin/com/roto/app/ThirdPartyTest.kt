package com.roto.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every library the app ships is named, with its licence, in the About dialog's list. */
class ThirdPartyTest {
    private val lines = ThirdParty.parse(
        checkNotNull(javaClass.getResource("/about/third-party.txt")).readText(),
    )
    private val shipped = System.getProperty("roto.runtimeModules").orEmpty().split(',').filter { it.isNotEmpty() }

    @Test
    fun `every shipped library has a line`() {
        assertTrue(shipped.isNotEmpty())
        assertEquals(emptyList(), shipped.filter { module -> lines.none { module.startsWith(it.prefix) } })
    }

    @Test
    fun `every line covers a shipped library`() {
        assertEquals(emptyList(), lines.filter { line -> shipped.none { it.startsWith(line.prefix) } })
    }
}
