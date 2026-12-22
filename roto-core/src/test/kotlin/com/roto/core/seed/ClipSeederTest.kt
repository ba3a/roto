package com.roto.core.seed

import com.roto.core.profile.Profile
import com.roto.core.render.ProfileRenderer
import com.roto.core.render.SyntheticWalk
import com.roto.core.render.SyntheticWalk.Companion.CLIP
import com.roto.core.render.SyntheticWalk.Companion.PROFILE
import com.roto.core.variant.VariantOf
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ClipSeederTest {

    private lateinit var tempRoot: Path
    private lateinit var walk: SyntheticWalk

    @BeforeTest
    fun setUp() {
        tempRoot = createTempDirectory("roto-seeder")
        walk = SyntheticWalk(tempRoot)
    }

    @AfterTest
    fun tearDown() {
        tempRoot.toFile().deleteRecursively()
    }

    private val seeder get() = ClipSeeder(walk.project)

    private fun render() = ProfileRenderer(walk.project, walk.ffmpeg).render(PROFILE, walk.folder)

    @Test
    fun `without a handoff there is nothing to seed`() {
        listOf<String?>(null, CLIP.id).forEach { name ->
            val error = assertFailsWith<SeedException> { seeder.clips(PROFILE, walk.folder, name) }

            assertContains(error.message.orEmpty(), "Render the clip first")
        }
        val error = assertFailsWith<SeedException> { seeder.seed(PROFILE, walk.folder, CLIP) }
        assertContains(error.message.orEmpty(), "Render the clip first")
    }

    @Test
    fun `a clip is chosen by name, or every clip with a handoff`() {
        val profile = PROFILE.copy(clips = listOf(CLIP, CLIP.copy(facing = "WEST")))
        render()

        assertEquals(listOf(CLIP), seeder.clips(profile, walk.folder))
        assertEquals(listOf(CLIP), seeder.clips(profile, walk.folder, CLIP.id))
        assertContains(
            assertFailsWith<SeedException> { seeder.clips(profile, walk.folder, "run_EAST") }.message.orEmpty(),
            "run_EAST",
        )
    }

    @Test
    fun `a variant is refused`() {
        val variant = Profile(variant = VariantOf("hero", emptyList()))

        val error = assertFailsWith<SeedException> { seeder.clips(variant, walk.folder) }

        assertContains(error.message.orEmpty(), "a variant has no handoffs")
    }

    @Test
    fun `a pair naming a missing ramp is refused with the clip`() {
        render()
        val clip = CLIP.copy(seed = SeedSettings(HalfCycle.SWAP, listOf(LimbPair("skin", "boots"))))

        val error = assertFailsWith<SeedException> { seeder.seed(PROFILE, walk.folder, clip) }

        assertContains(error.message.orEmpty(), "${CLIP.id}: Ramp 'boots'")
    }
}
