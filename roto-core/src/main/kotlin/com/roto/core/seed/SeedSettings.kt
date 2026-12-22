package com.roto.core.seed

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How `roto seed` proposes art for a clip's unpainted frames. Stored in `profile.json` as the clip's
 * `seed`. No stage reads it, so it is in no cache key.
 *
 * @property halfCycle how the second half of a walk is made from the first, or null when it is off
 * @property pairs the ramps of the near and far limbs. Only a swap reads them, and with none it seeds
 * nothing. They are kept whatever [halfCycle] is, so choosing another way does not lose them.
 * @property carryOver whether painted pixels are copied to the frames where the draft did not change
 */
@Serializable
data class SeedSettings(
    val halfCycle: HalfCycle? = null,
    val pairs: List<LimbPair> = emptyList(),
    val carryOver: Boolean = true,
)

/** How a frame's art is made from the frame half a cycle away. */
@Serializable
enum class HalfCycle {
    /** For a side view: near and far limb colours change places. */
    @SerialName("swap")
    SWAP,

    /** For a front or back view: the art is mirrored, and no colour changes. */
    @SerialName("flip")
    FLIP,
}

/**
 * The ramps of one limb on the near side and on the far side.
 *
 * @property near the ramp the near limb is painted in
 * @property far the ramp the far limb is painted in
 */
@Serializable
data class LimbPair(val near: String, val far: String) {
    init {
        require(near.isNotBlank() && far.isNotBlank()) { "seed.pairs must name a near and a far ramp" }
        require(near != far) { "seed.pairs names ramp '$near' as both near and far" }
    }
}
