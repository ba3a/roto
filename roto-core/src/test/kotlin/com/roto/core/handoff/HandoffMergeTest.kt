package com.roto.core.handoff

import com.roto.core.ase.AseCel
import com.roto.core.ase.AseLayer
import com.roto.core.ase.AseSprite
import com.roto.core.ase.AseTag
import com.roto.core.ase.AseTagDirection
import com.roto.core.image.Argb
import com.roto.core.image.IndexedRaster
import com.roto.core.palette.Palette
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HandoffMergeTest {

    private val black = Argb.of(0, 0, 0)
    private val red = Argb.of(200, 30, 30)
    private val white = Argb.of(255, 255, 255)
    private val palette = Palette(listOf(black, red, white))

    private fun render(
        frames: Int = 2,
        palette: Palette = this.palette,
        draftLabel: Int = 2,
        modelLabel: Int? = null,
    ) = HandoffRender(
        palette,
        width = 4,
        height = 3,
        frames = List(frames) { index ->
            HandoffFrame(
                durationMs = 100 + index,
                reference = IndexedRaster.of(4, 3) { _, _ -> 1 },
                draft = IndexedRaster.of(4, 3) { x, _ -> if (x == 1) draftLabel else 0 },
                model = modelLabel?.let { label -> IndexedRaster.of(4, 3) { _, _ -> label } },
            )
        },
    )

    private fun merge(existing: AseSprite?, render: HandoffRender) = HandoffMerge.merge(existing, render).sprite

    /** [sprite] with a seed layer above the draft, holding palette label [label] on [frames]. */
    private fun seeded(sprite: AseSprite, label: Int = 2, frames: List<Int> = listOf(1), visible: Boolean = true) =
        sprite.copy(
            layers = sprite.layers.take(2) + AseLayer(HandoffMerge.SEED, visible = visible, editable = false) +
                sprite.layers.drop(2),
            frames = sprite.frames.mapIndexed { index, frame ->
                val cels = frame.cels.map { if (it.layerIndex >= 2) it.copy(layerIndex = it.layerIndex + 1) else it }
                val image = IndexedRaster.of(4, 3) { x, _ -> if (x == 3) label else 0 }
                frame.copy(cels = if (index in frames) cels + AseCel(2, image) else cels)
            },
        )

    private fun AseSprite.seedCels() =
        frames.map { frame -> frame.cels.firstOrNull { layers[it.layerIndex].name == HandoffMerge.SEED } }

    @Test
    fun `the seed stays above the draft with its visibility, remapped by colour`() {
        val saved = seeded(painted(merge(null, render()), frame = 0), visible = false)

        val rerendered = HandoffMerge.merge(saved, render(palette = Palette(listOf(red, white, black))))

        assertEquals(emptyList(), rerendered.notes)
        assertEquals(listOf("reference", "draft", "roto seed", "art"), rerendered.sprite.layers.map { it.name })
        assertEquals(AseLayer("roto seed", visible = false, editable = false), rerendered.sprite.layers[2])
        assertEquals(1, rerendered.sprite.seedCels()[1]!!.image[3, 0])
    }

    @Test
    fun `a seed colour that left the palette removes the seed with a note`() {
        val saved = seeded(merge(null, render()))

        val rerendered = HandoffMerge.merge(saved, render(palette = Palette(listOf(black, white)), draftLabel = 1))

        assertEquals(listOf("reference", "draft", "art"), rerendered.sprite.layers.map { it.name })
        assertContains(rerendered.notes.single(), "seed layer was removed")
        assertContains(rerendered.notes.single(), "#c81e1e")
    }

    @Test
    fun `a changed canvas removes the seed with a note when no artist layer holds pixels`() {
        val saved = seeded(merge(null, render()))
        val empty = List(2) { HandoffFrame(100, IndexedRaster(5, 3), IndexedRaster(5, 3)) }
        val bigger = HandoffRender(palette, 5, 3, empty)

        val rerendered = HandoffMerge.merge(saved, bigger)

        assertEquals(listOf("reference", "draft", "art"), rerendered.sprite.layers.map { it.name })
        assertContains(rerendered.notes.single(), "5x3")
        assertEquals(5, rerendered.sprite.width)
        assertFailsWith<IllegalArgumentException> { merge(painted(merge(null, render()), frame = 0), bigger) }
    }

    @Test
    fun `a seed on a removed key frame never counts as art`() {
        val saved = seeded(merge(null, render(frames = 3)), frames = listOf(1, 2))

        val rerendered = merge(saved, render(frames = 2))

        assertEquals(2, rerendered.frames.size)
        assertEquals(2, rerendered.seedCels()[1]!!.image[3, 0])
        assertEquals(listOf("reference", "draft", "art"), merge(saved, render(frames = 1)).layers.map { it.name })
    }

    /** What the artist painted: palette label 2, red, on the art layer of [frame]. */
    private fun painted(sprite: AseSprite, frame: Int, x: Int = 2): AseSprite {
        val art = sprite.layers.indexOfFirst { it.name == HandoffMerge.ART }
        val frames = sprite.frames.toMutableList()
        val stroke = IndexedRaster.of(2, 2) { px, _ -> if (px == 0) 2 else 0 }
        frames[frame] = frames[frame].copy(cels = frames[frame].cels + AseCel(art, stroke, x, y = 1))
        return sprite.copy(frames = frames)
    }

    @Test
    fun `a first handoff has reference, draft and an empty art layer over a transparent entry 0`() {
        val sprite = merge(null, render())

        assertEquals(listOf(Argb.TRANSPARENT, black, red, white), sprite.palette)
        assertEquals(0, sprite.transparentIndex)
        assertEquals(listOf("reference", "draft", "art"), sprite.layers.map { it.name })
        assertEquals(false, sprite.layers.first().editable)
        assertEquals(listOf(100, 101), sprite.frames.map { it.durationMs })
        assertEquals(listOf(0 to 102, 1 to 255), sprite.frames.first().cels.map { it.layerIndex to it.opacity })
    }

    @Test
    fun `re-rendering rewrites reference and draft and keeps the art exactly`() {
        val saved = painted(merge(null, render()), frame = 1)

        val rerendered = merge(saved, render(draftLabel = 3))

        assertEquals(saved.frames[1].cels.last(), rerendered.frames[1].cels.last())
        assertEquals(3, rerendered.frames[1].cels[1].image[1, 0])
        assertEquals(2, rerendered.frames[0].cels.size)
    }

    @Test
    fun `layers the artist added come through, and hidden roto layers stay hidden`() {
        val first = merge(null, render())
        val saved = first.copy(
            layers = listOf(first.layers[0].copy(visible = false)) + first.layers.drop(1) +
                AseLayer("shadow", opacity = 128),
        )

        val rerendered = merge(saved, render())

        assertEquals(listOf("reference", "draft", "art", "shadow"), rerendered.layers.map { it.name })
        assertEquals(false, rerendered.layers[0].visible)
        assertEquals(128, rerendered.layers[3].opacity)
    }

    @Test
    fun `art colours follow a reordered palette`() {
        val saved = painted(merge(null, render()), frame = 0)

        val rerendered = merge(saved, render(palette = Palette(listOf(red, white, black))))

        // Red was entry 2 and is now entry 1.
        assertEquals(1, rerendered.frames[0].cels.last().image[0, 0])
        assertEquals(red, rerendered.palette[rerendered.frames[0].cels.last().image[0, 0]])
        assertEquals(0, rerendered.frames[0].cels.last().image[1, 0])
    }

    @Test
    fun `a palette that lost an art colour is refused`() {
        val saved = painted(merge(null, render()), frame = 0)

        val error = assertFailsWith<IllegalArgumentException> {
            merge(saved, render(palette = Palette(listOf(black, white)), draftLabel = 1))
        }

        assertContains(error.message.orEmpty(), "#c81e1e")
    }

    @Test
    fun `fewer key frames may drop empty art but not painted art`() {
        val painted = painted(merge(null, render(frames = 3)), frame = 2)

        val error = assertFailsWith<IllegalArgumentException> { merge(painted, render(frames = 2)) }

        assertContains(error.message.orEmpty(), "Frame 3 holds art")
        val unpainted = painted(merge(null, render(frames = 3)), frame = 1)
        assertEquals(2, merge(unpainted, render(frames = 2)).frames.size)
    }

    @Test
    fun `re-rendering keeps the tags and clamps their end to the last frame`() {
        val walk = AseTag("walk", 0, 2, 2, AseTagDirection.PING_PONG, Argb.of(1, 2, 3))
        val saved = merge(null, render(frames = 3)).copy(tags = listOf(walk))

        assertEquals(listOf(walk), merge(saved, render(frames = 3)).tags)
        assertEquals(listOf(walk.copy(to = 1)), merge(saved, render(frames = 2)).tags)
    }

    @Test
    fun `a tag that would start past the last frame is refused by name`() {
        val saved = merge(null, render(frames = 3)).copy(tags = listOf(AseTag("turn", 2, 2)))

        val error = assertFailsWith<IllegalArgumentException> { merge(saved, render(frames = 2)) }

        assertContains(error.message.orEmpty(), "Tag 'turn'")
    }

    @Test
    fun `a changed canvas size is refused while an artist layer holds pixels`() {
        val saved = painted(merge(null, render()), frame = 0)

        val bigger = HandoffRender(palette, 5, 3, listOf(HandoffFrame(100, IndexedRaster(5, 3), IndexedRaster(5, 3))))

        assertFailsWith<IllegalArgumentException> { merge(saved, bigger) }
    }

    @Test
    fun `a handoff without an art layer gets one`() {
        val first = merge(null, render())
        val stripped = first.copy(layers = first.layers.take(2))

        assertEquals(listOf("reference", "draft", "art"), merge(stripped, render()).layers.map { it.name })
    }

    @Test
    fun `the model layer sits below reference at 40 percent and is rewritten`() {
        val first = merge(null, render(modelLabel = 3))

        assertEquals(listOf("model", "reference", "draft", "art"), first.layers.map { it.name })
        val cels = first.frames.first().cels
        assertEquals(listOf(0 to 102, 1 to 102, 2 to 255), cels.map { it.layerIndex to it.opacity })
        assertEquals(3, first.frames[0].cels[0].image[0, 0])

        val rerendered = merge(first, render(modelLabel = 1))
        assertEquals(1, rerendered.frames[1].cels[0].image[0, 0])
    }

    @Test
    fun `a hidden model layer stays hidden`() {
        val first = merge(null, render(modelLabel = 3))
        val saved = first.copy(layers = listOf(first.layers[0].copy(visible = false)) + first.layers.drop(1))

        assertEquals(false, merge(saved, render(modelLabel = 3)).layers[0].visible)
    }

    @Test
    fun `art survives a model being added, with its layer renumbered`() {
        val saved = painted(merge(null, render()), frame = 1)

        val withModel = merge(saved, render(modelLabel = 3))

        assertEquals(3, withModel.frames[1].cels.last().layerIndex)
        assertEquals(saved.frames[1].cels.last().image, withModel.frames[1].cels.last().image)
        assertEquals(HandoffMerge.ART, withModel.layers[3].name)
    }

    @Test
    fun `removing the model removes only the model layer and keeps every artist layer`() {
        val first = merge(null, render(modelLabel = 3))
        val saved = painted(first.copy(layers = first.layers + AseLayer("shadow")), frame = 0)

        val without = merge(saved, render())

        assertEquals(listOf("reference", "draft", "art", "shadow"), without.layers.map { it.name })
        assertEquals(saved.frames[0].cels.last().image, without.frames[0].cels.last().image)
        assertEquals(2, without.frames[0].cels.last().layerIndex)
    }

    @Test
    fun `a handoff without a model is the same as before`() {
        val sprite = merge(null, render())

        assertEquals(listOf("reference", "draft", "art"), sprite.layers.map { it.name })
        assertEquals(2, sprite.frames[0].cels.size)
    }
}
