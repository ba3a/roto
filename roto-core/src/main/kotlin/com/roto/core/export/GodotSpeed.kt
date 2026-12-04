package com.roto.core.export

private const val MS_PER_SECOND = 1000L

/**
 * The speed of a Godot animation, in frames per second. A frame there lasts a number of units of
 * `1 / speed` seconds, and the natural unit is the greatest common divisor of the durations, which gives
 * a speed of `1000 / divisor`. The speed is kept a whole number: when that quotient is not one, it is
 * the artist's choice, or else the quotient rounded half up and at least 1.
 */
object GodotSpeed {

    /** Whether frames lasting [durationsMs] have a whole speed of their own, which leaves nothing to choose. */
    fun isWhole(durationsMs: List<Int>): Boolean = MS_PER_SECOND % divisor(durationsMs) == 0L

    /** The speed for frames lasting [durationsMs]; [chosen] applies only while their own speed is not whole. */
    fun of(durationsMs: List<Int>, chosen: Int? = null): Int {
        require(chosen == null || chosen >= 1) { "A chosen speed is at least 1, got $chosen" }
        val divisor = divisor(durationsMs)
        if (MS_PER_SECOND % divisor == 0L) return (MS_PER_SECOND / divisor).toInt()
        return chosen ?: maxOf(1L, (2 * MS_PER_SECOND + divisor) / (2 * divisor)).toInt()
    }

    private fun divisor(durationsMs: List<Int>): Long {
        require(durationsMs.isNotEmpty() && durationsMs.all { it >= 1 }) {
            "A speed needs durations of at least 1 ms, got $durationsMs"
        }
        return durationsMs.fold(0L) { divisor, duration -> gcd(divisor, duration.toLong()) }
    }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
}
