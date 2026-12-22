package com.roto.core.seed

/**
 * What one seed run did to a clip. Frame numbers are 0-based here and 1-based in [lines], as the
 * editor shows them.
 *
 * @property clip the clip's id
 * @property frames how many key frames the clip has
 * @property nothingToSeed whether every frame holds art
 * @property halfCycle the frames seeded from half a cycle away
 * @property skipped why the half-cycle seed did not run, or null when it did
 * @property unmarked the painted frames that had no near mark, so every near colour changed
 * @property faded the painted frames whose art at reduced opacity was seeded at full opacity
 * @property missing the unpainted frames that got no seed
 */
data class SeedReport(
    val clip: String,
    val frames: Int,
    val nothingToSeed: Boolean = false,
    val halfCycle: List<Int> = emptyList(),
    val skipped: String? = null,
    val unmarked: List<Int> = emptyList(),
    val faded: List<Int> = emptyList(),
    val missing: List<Int> = emptyList(),
) {
    /** The report as printed: one line for the clip, then its notes, indented. */
    val lines: List<String>
        get() {
            if (nothingToSeed) return listOf("$clip: Nothing to seed")
            val count = halfCycle.size
            val ways = if (count == 0) "" else ": $count half-cycle"
            return listOfNotNull(
                "$clip: $count of $frames frames seeded$ways",
                skipped?.let { "  half-cycle skipped: $it" },
                note(unmarked) { "  no near mark on $it: every near colour changed" },
                note(faded) { "  reduced opacity on $it: seeded at full opacity" },
                note(missing) { "  no seed on $it" },
            )
        }

    private fun note(indices: List<Int>, text: (String) -> String): String? {
        if (indices.isEmpty()) return null
        val word = if (indices.size == 1) "frame" else "frames"
        return text("$word ${indices.joinToString { "${it + 1}" }}")
    }
}
