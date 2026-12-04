package com.roto.core.export

import com.roto.core.image.PngCodec
import com.roto.core.process.ProcessRunner
import com.roto.core.video.Ffmpeg
import com.roto.core.video.ffmpegSeconds
import java.nio.file.Files
import java.nio.file.Path

private const val TEMPORARY_PREFIX = "roto-webp"
private const val LIST_NAME = "frames.ffconcat"
private const val OUTPUT_NAME = "animation.webp"
private const val NAME_DIGITS = 3

/** The rate that makes one tick of a still input a millisecond; the default of 25 rounds durations to 40 ms. */
private const val FRAME_RATE = 1000

/**
 * Writes a lossless animated WebP through `ffmpeg`, run by [runner]: the prepared frames go to a temporary
 * folder as PNG, with a concat list giving their durations, and [WebpTiming] corrects the one duration
 * `ffmpeg` gets wrong. `ffmpeg` merges identical neighbouring frames, adding their durations, and writes a
 * still picture when all frames are identical.
 *
 * The same input gives the same bytes with one `ffmpeg` version. A missing or incapable `ffmpeg` fails with
 * a [com.roto.core.video.VideoToolException]; [Ffmpeg.webpUnavailable] tells beforehand.
 */
class WebpEncoder(runner: ProcessRunner) : AnimationEncoder {

    private val ffmpeg = Ffmpeg(runner)

    override fun encode(frames: ExportFrames, options: AnimationOptions): ByteArray {
        val prepared = ExportPreparation.prepare(frames, options)
        val folder = Files.createTempDirectory(TEMPORARY_PREFIX)
        try {
            val list = writeInput(prepared, folder)
            val target = folder.resolve(OUTPUT_NAME)
            ffmpeg.encodeAnimatedWebp(list, prepared.loop, target)
            return WebpTiming.withTotal(Files.readAllBytes(target), prepared.frames.sumOf { it.durationMs.toLong() })
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    /** Writes the frames of [frames] into [folder] and returns the concat list that names them. */
    private fun writeInput(frames: ExportFrames, folder: Path): Path {
        val list = StringBuilder("ffconcat version 1.0\n")
        frames.frames.forEachIndexed { i, frame ->
            val name = "${i.toString().padStart(NAME_DIGITS, '0')}.png"
            PngCodec.write(frame.image, folder.resolve(name))
            list.append("file ").append(name).append('\n')
            list.append("option framerate ").append(FRAME_RATE).append('\n')
            list.append("duration ").append(ffmpegSeconds(frame.durationMs.toLong())).append('\n')
        }
        return Files.writeString(folder.resolve(LIST_NAME), list)
    }
}
