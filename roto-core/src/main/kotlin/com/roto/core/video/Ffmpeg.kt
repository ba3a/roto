package com.roto.core.video

import com.roto.core.cache.RasterSequenceCacheCodec
import com.roto.core.image.PngCodec
import com.roto.core.image.Raster
import com.roto.core.process.ProcessResult
import com.roto.core.process.ProcessRunner
import com.roto.core.process.SystemProcessRunner
import com.roto.core.profile.TimeRange
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

private const val MS_PER_SECOND = 1000L
private const val MS_DIGITS = 3
private const val ANIMATED_WEBP = "libwebp_anim"

/** [ms] as the decimal seconds `ffmpeg` takes, written without the locale or a float. */
internal fun ffmpegSeconds(ms: Long): String =
    "${ms / MS_PER_SECOND}.${(ms % MS_PER_SECOND).toString().padStart(MS_DIGITS, '0')}"

/**
 * Drives the `ffmpeg` and `ffprobe` programs on `PATH`: Roto never decodes video itself.
 *
 * Frames are decoded upright (`ffmpeg` applies a phone video's display rotation), scaled to a working
 * height with an area filter, and converted to 8-bit RGB. Scaling and conversion run with swscale's
 * `bitexact` flag, which keeps them off CPU-specific code paths, so one `ffmpeg` [version] gives the
 * same pixels on every machine.
 */
class Ffmpeg(
    private val runner: ProcessRunner = SystemProcessRunner,
    private val ffmpeg: String = "ffmpeg",
    private val ffprobe: String = "ffprobe",
) {

    /**
     * The first line of `ffmpeg -version`. Decoders and filters change between releases, so a stage
     * whose output comes from `ffmpeg` puts this in its cache key.
     */
    val version: String by lazy {
        run(ffmpeg, listOf("-version")).stdout.toString(Charsets.UTF_8).lineSequence().first().trim()
    }

    /**
     * Why this `ffmpeg` cannot write animated WebP, or `null` when it can. Asked for once. Only the
     * `libwebp_anim` encoder will do: plain `libwebp` blends frames, so transparent pixels ghost.
     */
    val webpUnavailable: String? by lazy {
        try {
            val encoders = run(ffmpeg, listOf("-hide_banner", "-encoders")).stdout.toString(Charsets.UTF_8)
            // Each line is the capability flags, the encoder's name, then its description.
            val found = encoders.lineSequence().any { it.trim().split(' ').getOrNull(1) == ANIMATED_WEBP }
            if (found) null else "This ffmpeg has no $ANIMATED_WEBP encoder, which WebP needs."
        } catch (e: VideoToolException) {
            e.message
        }
    }

    /** Size, duration, frame rate and rotation of [source]'s first video stream. */
    fun probe(source: Path): VideoInfo {
        val result = run(
            ffprobe,
            listOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams", "-select_streams", "v:0") +
                source.toString(),
        )
        return try {
            FfprobeParser.parse(result.stdout.toString(Charsets.UTF_8))
        } catch (e: IllegalArgumentException) {
            throw VideoToolException("$source: ${e.message}", e)
        }
    }

    /**
     * Extracts [range] of [source] into [folder] as frames named by [RasterSequenceCacheCodec], taken
     * at an even [frameRate] and scaled to [height] pixels, the width following the aspect ratio.
     */
    fun extractRange(source: Path, range: TimeRange, frameRate: FrameRate, height: Int, folder: Path) {
        require(height > 0) { "Working height must be positive, got $height" }
        // ffmpeg reads the whole output path as a pattern, so a '%' in the folder would garble it.
        require('%' !in folder.toString()) { "ffmpeg cannot write frames under a path containing '%': $folder" }
        run(
            ffmpeg,
            listOf("-v", "error", "-nostdin", "-y", "-ss", ffmpegSeconds(range.startMs), "-i", source.toString()) +
                listOf("-t", ffmpegSeconds(range.durationMs), "-an", "-sn", "-dn") +
                listOf("-vf", "fps=$frameRate,${scale(height)}", "-start_number", "0") +
                folder.resolve(RasterSequenceCacheCodec.PRINTF_PATTERN).toString(),
        )
        if (!Files.isRegularFile(folder.resolve(RasterSequenceCacheCodec.fileName(0)))) {
            throw VideoToolException("$source: ffmpeg extracted no frames from ${range.startMs}..${range.endMs} ms")
        }
    }

    /** The frame of [source] shown at [timeMs], scaled to [height] pixels; for filmstrips and pickers. */
    fun thumbnail(source: Path, timeMs: Long, height: Int): Raster {
        require(timeMs >= 0) { "Thumbnail time must not be negative, got $timeMs" }
        return onePicture(source, height, listOf("-ss", ffmpegSeconds(timeMs)), "at $timeMs ms")
    }

    /**
     * The photo [source], scaled to [height] pixels. Never with a seek: `-ss 0` skips the one frame of
     * a real photo, and `ffmpeg` exits happy with nothing to show.
     */
    fun photo(source: Path, height: Int): Raster = onePicture(source, height, seek = emptyList(), "in the photo")

    /**
     * Writes the pictures of the concat list [list] to [target] as a lossless animated WebP, which repeats
     * forever when [loop] is set and otherwise plays once. Timestamps pass through in milliseconds.
     */
    fun encodeAnimatedWebp(list: Path, loop: Boolean, target: Path) {
        run(
            ffmpeg,
            listOf("-v", "error", "-nostdin", "-y", "-f", "concat", "-safe", "0", "-i", list.toString()) +
                listOf("-fps_mode", "passthrough", "-enc_time_base", "1/1000") +
                listOf("-c:v", ANIMATED_WEBP, "-lossless", "1", "-loop", if (loop) "0" else "1") +
                listOf("-f", "webp", target.toString()),
        )
        if (!Files.isRegularFile(target)) throw VideoToolException("ffmpeg wrote no WebP to $target")
    }

    private fun onePicture(source: Path, height: Int, seek: List<String>, where: String): Raster {
        require(height > 0) { "Picture height must be positive, got $height" }
        val result = run(
            ffmpeg,
            listOf("-v", "error", "-nostdin") + seek + listOf("-i", source.toString()) +
                listOf("-an", "-sn", "-dn", "-frames:v", "1", "-vf", scale(height)) +
                listOf("-f", "image2pipe", "-c:v", "png", "-"),
        )
        if (result.stdout.isEmpty()) throw VideoToolException("$source: ffmpeg found no frame $where")
        return PngCodec.read(ByteArrayInputStream(result.stdout))
    }

    private fun run(program: String, arguments: List<String>): ProcessResult {
        val result = try {
            runner.run(listOf(program) + arguments, workingDirectory = null)
        } catch (e: IOException) {
            throw VideoToolException("Could not start $program. Roto needs ffmpeg and ffprobe installed on PATH.", e)
        }
        if (result.exitCode != 0) {
            val reason = result.stderr.lines().filter { it.isNotBlank() }.takeLast(ERROR_LINES).joinToString("\n")
            throw VideoToolException("$program failed with exit code ${result.exitCode}: $reason")
        }
        return result
    }

    private companion object {
        const val ERROR_LINES = 5
        const val SCALE_FLAGS = "area+accurate_rnd+full_chroma_int+bitexact"

        /** Scales to [height], keeping the aspect ratio, and converts to 8-bit RGB in the same exact pass. */
        fun scale(height: Int): String = "scale=-1:$height:flags=$SCALE_FLAGS,format=rgb24"
    }
}
