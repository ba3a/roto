package com.roto.core.seed

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How `roto seed` proposes art for a clip's unpainted frames. Stored in `profile.json` as the clip's
 * `seed`. No stage reads it, so it is in no cache key.
 *
 * @property halfCycle how the second half of a walk is made from the first, or null when it is off
 */
@Serializable
data class SeedSettings(val halfCycle: HalfCycle? = null)

/**
 * How a frame's art is made from the frame half a cycle away. Stored as an object whose `type` names
 * the kind.
 */
@Serializable
sealed interface HalfCycle {

    /**
     * For a side view: near and far limb colours change places.
     *
     * @property pairs the ramps of the near and far limbs; with none, nothing is seeded
     */
    @Serializable
    @SerialName("swap")
    data class Swap(val pairs: List<LimbPair> = emptyList()) : HalfCycle

    /** For a front or back view: the art is mirrored, and no colour changes. */
    @Serializable
    @SerialName("flip")
    data object Flip : HalfCycle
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
        require(near.isNotBlank() && far.isNotBlank()) { "seed.halfCycle.pairs must name a near and a far ramp" }
        require(near != far) { "seed.halfCycle.pairs names ramp '$near' as both near and far" }
    }
}
