package com.roto.app

import kotlin.time.Duration

private const val MIN_STEPS_FOR_ETA = 3
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
private const val CLOCK_DIGITS = 2

/** The one-line progress text of a running task: "Rendering 3 of 8, ~1:42 left". Pure; the caller supplies the clock. */
internal object ProgressLine {
    /** Shown when the number of steps is not known. */
    const val UNKNOWN = "Working…"

    /**
     * [verb] with [done] of [total] steps, and the time left once [done] reaches three.
     * The time left is [elapsed] spread evenly over the steps done, rounded to a second, `~m:ss`,
     * or `~h:mm:ss` over one hour. A null or empty [total] gives [UNKNOWN].
     */
    fun format(verb: String, done: Int, total: Int?, elapsed: Duration): String {
        if (total == null || total <= 0) return UNKNOWN
        val count = "$verb $done of $total"
        if (done < MIN_STEPS_FOR_ETA || done >= total) return count
        val leftMs = elapsed.inWholeMilliseconds * (total - done) / done
        return "$count, ~${clock((leftMs + MS_HALF) / MS_PER_SECOND)} left"
    }

    private const val MS_PER_SECOND = 1000L
    private const val MS_HALF = 500L

    private fun clock(seconds: Long): String {
        val minutes = seconds / SECONDS_PER_MINUTE % SECONDS_PER_MINUTE
        val rest = (seconds % SECONDS_PER_MINUTE).toString().padStart(CLOCK_DIGITS, '0')
        if (seconds < SECONDS_PER_HOUR) return "${seconds / SECONDS_PER_MINUTE}:$rest"
        return "${seconds / SECONDS_PER_HOUR}:${minutes.toString().padStart(CLOCK_DIGITS, '0')}:$rest"
    }
}
