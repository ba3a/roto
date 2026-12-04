package com.roto.core.export

import com.roto.core.image.Argb
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.process.FakeProcessRunner
import com.roto.core.video.VideoToolException
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class WebpEncoderTest {

    private val red = Argb.of(200, 0, 0)
    private val unscaled = AnimationOptions(scale = 1)

    private fun solid(colour: Int) = Raster.of(3, 2) { _, _ -> colour }

    private fun frames(durations: List<Int>, loop: Boolean = true) = ExportFrames(
        "walk_down",
        loop,
        durations.mapIndexed { i, ms -> ExportFrame(solid(Argb.of(i, 0, 0)), ms) },
    )

    /** Stands in for ffmpeg: keeps what it was given and writes [output] where asked. */
    private class FakeWebp(private val output: ByteArray) {
        var list = ""
        var pictures = emptyList<Raster>()
        lateinit var folder: Path
        val runner = FakeProcessRunner { command ->
            val listFile = Path.of(command[command.indexOf("-i") + 1])
            folder = listFile.parent
            list = listFile.readText()
            pictures = list.lines().filter { it.startsWith("file ") }
                .map { PngCodec.read(folder.resolve(it.removePrefix("file "))) }
            Path.of(command.last()).writeBytes(output)
            FakeProcessRunner.success()
        }
    }

    private val animated = WebpLayout.file(WebpLayout.frame(33), WebpLayout.frame(1_500), WebpLayout.frame(40))

    @Test
    fun `ffmpeg gets a concat list of PNG frames with millisecond durations`() {
        val fake = FakeWebp(animated)

        WebpEncoder(fake.runner).encode(frames(listOf(33, 1_500, 7)), unscaled)

        val command = fake.runner.commands.single()
        assertEquals(
            listOf(
                "ffmpeg", "-v", "error", "-nostdin", "-y", "-f", "concat", "-safe", "0",
                "-i", command[10], "-fps_mode", "passthrough", "-enc_time_base", "1/1000",
                "-c:v", "libwebp_anim", "-lossless", "1", "-loop", "0", "-f", "webp", command.last(),
            ),
            command,
        )
        assertEquals(fake.folder, Path.of(command.last()).parent)
        assertEquals(
            "ffconcat version 1.0\n" +
                "file 000.png\noption framerate 1000\nduration 0.033\n" +
                "file 001.png\noption framerate 1000\nduration 1.500\n" +
                "file 002.png\noption framerate 1000\nduration 0.007\n",
            fake.list,
        )
    }

    @Test
    fun `an animation that plays once asks for one loop`() {
        val fake = FakeWebp(animated)

        WebpEncoder(fake.runner).encode(frames(listOf(33, 1_500, 7), loop = false), unscaled)

        val command = fake.runner.commands.single()
        assertEquals("1", command[command.indexOf("-loop") + 1])
    }

    @Test
    fun `the frames are written prepared`() {
        val fake = FakeWebp(animated)
        val source = frames(listOf(33, 1_500, 7))
        val options = AnimationOptions(scale = 3, background = red)

        WebpEncoder(fake.runner).encode(source, options)

        assertEquals(ExportPreparation.prepare(source, options).frames.map { it.image }, fake.pictures)
    }

    @Test
    fun `the last duration makes up the clip's total`() {
        val bytes = WebpEncoder(FakeWebp(animated).runner).encode(frames(listOf(33, 1_500, 7)), unscaled)

        assertEquals(listOf(33, 1_500, 7), WebpLayout.durations(bytes))
    }

    @Test
    fun `the temporary folder is deleted`() {
        val fake = FakeWebp(animated)

        WebpEncoder(fake.runner).encode(frames(listOf(33, 1_500, 7)), unscaled)

        assertFalse(fake.folder.exists())
    }

    @Test
    fun `a failing ffmpeg reports its reason and leaves no folder`() {
        var folder: Path? = null
        val runner = FakeProcessRunner { command ->
            folder = Path.of(command.last()).parent
            FakeProcessRunner.failure(1, "Unknown encoder 'libwebp_anim'")
        }

        val error = assertFailsWith<VideoToolException> {
            WebpEncoder(runner).encode(frames(listOf(33)), unscaled)
        }

        assertContains(error.message.orEmpty(), "Unknown encoder")
        assertFalse(folder!!.exists())
    }

    @Test
    fun `an ffmpeg that writes nothing is an error`() {
        val runner = FakeProcessRunner { FakeProcessRunner.success() }

        val error = assertFailsWith<VideoToolException> {
            WebpEncoder(runner).encode(frames(listOf(33)), unscaled)
        }

        assertContains(error.message.orEmpty(), "no WebP")
    }

    @Test
    fun `a missing ffmpeg points at PATH`() {
        val runner = FakeProcessRunner { throw IOException("Cannot run program \"ffmpeg\"") }

        val error = assertFailsWith<VideoToolException> {
            WebpEncoder(runner).encode(frames(listOf(33)), unscaled)
        }

        assertContains(error.message.orEmpty(), "PATH")
    }

    @Test
    fun `a still picture is returned unchanged`() {
        val still = WebpLayout.file(WebpChunk("VP8L", byteArrayOf(1, 2, 3)))

        assertContentEquals(still, WebpEncoder(FakeWebp(still).runner).encode(frames(listOf(33, 40)), unscaled))
    }
}
