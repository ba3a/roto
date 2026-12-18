package com.roto.app

import com.roto.core.process.ProcessRunner
import com.roto.core.video.Ffmpeg
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class AboutModelTest {
    private val opened = mutableListOf<String>()
    private val noFfmpeg = Ffmpeg(ProcessRunner { _, _ -> throw IOException("no ffmpeg") })

    private fun model(browser: Browser = Browser { opened += it }) =
        AboutModel(browser, noFfmpeg, property = { it })

    @Test
    fun `the licence is Roto's, then the libraries`() {
        val licence = model().licence

        assertContains(licence, "Apache License")
        assertContains(licence, "Skia: BSD 3-Clause")
    }

    @Test
    fun `a missing ffmpeg is named in the details`() = runBlocking {
        val model = model()

        model.refresh()

        assertContains(model.details, "Roto ${model.version}\n")
        assertContains(model.details, "ffmpeg: not available.")
    }

    @Test
    fun `a link opens in the browser, and a failure is shown`() = runBlocking {
        val model = model()
        model.follow(AboutLink.WEBSITE)
        assertEquals(listOf(AboutLink.WEBSITE.url), opened)
        assertNull(model.message)

        val failing = model(Browser { throw IOException("No browser") })
        failing.follow(AboutLink.SOURCE)
        assertEquals("No browser", failing.message)
    }

    @Test
    fun `the dialog opens with the licence hidden`() {
        val model = model()
        model.show()
        model.toggleLicence()
        model.close()

        model.show()

        assertFalse(model.licenceShown)
    }
}
