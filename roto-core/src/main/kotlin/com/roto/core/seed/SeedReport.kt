package com.roto.core.seed

/**
 * A part whose place on an unpainted frame was not found.
 *
 * @property frame the frame, 0-based
 * @property part the part's name
 * @property cost the best match's share of a full mismatch, in percent
 */
data class LostPart(val frame: Int, val part: String, val cost: Int)

/**
 * A part taken from another clip.
 *
 * @property part the part's name
 * @property from the lending clip's id
 * @property faded whether its cel is at reduced opacity, so it was seeded at full opacity
 */
data class BorrowedPart(val part: String, val from: String, val faded: Boolean = false)

/**
 * A clip that could not lend its parts.
 *
 * @property clip the clip's id
 * @property reason why
 */
data class SkippedLender(val clip: String, val reason: String)

/**
 * What one seed run did to a clip. Frame numbers are 0-based here and 1-based in [lines], as the
 * editor shows them.
 *
 * @property clip the clip's id
 * @property frames how many key frames the clip has
 * @property nothingToSeed whether every frame holds art
 * @property halfCycle the frames seeded from half a cycle away
 * @property parts the frames seeded with part stamps
 * @property carried the frames seeded with carried-over pixels
 * @property skipped why the half-cycle seed did not run, or null when it did
 * @property unmarked the painted frames that had no near mark, so every near colour changed
 * @property faded the frames whose art or part at reduced opacity was seeded at full opacity
 * @property lost the parts not found on a frame
 * @property borrowed the parts taken from other clips
 * @property unused the clips that could not lend their parts
 * @property missing the unpainted frames that got no seed
 */
data class SeedReport(
    val clip: String,
    val frames: Int,
    val nothingToSeed: Boolean = false,
    val halfCycle: List<Int> = emptyList(),
    val parts: List<Int> = emptyList(),
    val carried: List<Int> = emptyList(),
    val skipped: String? = null,
    val unmarked: List<Int> = emptyList(),
    val faded: List<Int> = emptyList(),
    val lost: List<LostPart> = emptyList(),
    val missing: List<Int> = emptyList(),
    val borrowed: List<BorrowedPart> = emptyList(),
    val unused: List<SkippedLender> = emptyList(),
) {
    /** The report as printed: one line for the clip, then its notes, indented. */
    val lines: List<String>
        get() {
            if (nothingToSeed) return listOf("$clip: Nothing to seed")
            val count = (halfCycle + parts + carried).distinct().size
            val counts = listOf(halfCycle.size to "half-cycle", parts.size to "parts", carried.size to "carry-over")
                .filter { it.first > 0 }.joinToString { "${it.first} ${it.second}" }
            val ways = if (counts.isEmpty()) "" else ": $counts"
            val lenders = borrowed.joinToString { "${it.part} from ${it.from}" }
            val from = if (lenders.isEmpty()) "" else "; $lenders"
            val faint = borrowed.filter { it.faded }
                .map { "  reduced opacity on ${it.part} from ${it.from}: seeded at full opacity" }
            val clipLines = listOfNotNull(
                "$clip: $count of $frames frames seeded$ways$from",
                skipped?.let { "  half-cycle skipped: $it" },
                note(unmarked) { "  no near mark on $it: every near colour changed" },
                note(faded) { "  reduced opacity on $it: seeded at full opacity" },
            )
            val notFound = lost.map { "  frame ${it.frame + 1}: ${it.part} not found (cost ${it.cost} %)" }
            val notUsed = unused.map { "  ${it.clip} not used for parts: ${it.reason}" }
            return clipLines + notUsed + faint + notFound + listOfNotNull(note(missing) { "  no seed on $it" })
        }

    private fun note(indices: List<Int>, text: (String) -> String): String? {
        if (indices.isEmpty()) return null
        val word = if (indices.size == 1) "frame" else "frames"
        return text("$word ${indices.joinToString { "${it + 1}" }}")
    }
}
