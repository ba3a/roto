package com.roto.core.seed

import com.roto.core.ase.AseCodec
import com.roto.core.ase.AseSprite
import com.roto.core.image.IndexedRaster
import com.roto.core.profile.Clip
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Another clip that may lend its parts: its id and its handoff. */
internal class Lender(val clip: String, val handoff: Path)

/**
 * A part taken from the clip [from]: the drawing of its first pose and the [draft] under it, both in
 * the borrowing file's palette indices.
 */
internal class LentPart(
    val name: String,
    val from: String,
    val image: IndexedRaster,
    val draft: IndexedRaster,
    val faded: Boolean,
)

/** The parts a clip borrows, and the lenders that could not give one. */
internal class Borrowed(val parts: List<LentPart>, val skipped: List<SkippedLender>) {

    /** Nothing borrowed. */
    companion object {
        val NONE = Borrowed(emptyList(), emptyList())
    }
}

/**
 * The part layers of a profile's handoffs as a library: a clip without a layer `part <name>` takes it
 * from the first other clip of its facing, in profile order, that has drawn it. An empty layer of
 * that name in the clip's own handoff opts out. Colours are matched by value.
 */
internal object PartLibrary {

    /** The rendered clips that may lend to [clip], in profile order. */
    fun lenders(profile: Profile, folder: ProfileFolder, clip: Clip): List<Lender> =
        profile.clips.filter { it.facing == clip.facing && it.id != clip.id }
            .map { Lender(it.id, folder.handoffFile(it)) }
            .filter { Files.exists(it.handoff) }

    /** What [target], the handoff of a clip, takes from [lenders]. */
    fun borrow(target: AseSprite, lenders: List<Lender>): Borrowed {
        val taken = SeedSource.partNames(target).mapTo(mutableSetOf()) { it.lowercase() }
        val parts = mutableListOf<LentPart>()
        val skipped = mutableListOf<SkippedLender>()
        lenders.forEach { lender ->
            val source = try {
                SeedSource.read(AseCodec.read(lender.handoff), lender.clip)
            } catch (e: IOException) {
                skipped += unreadable(lender, e)
                return@forEach
            } catch (e: IllegalArgumentException) {
                skipped += unreadable(lender, e)
                return@forEach
            }
            val offer = offer(lender.clip, source, target, taken)
            parts += offer.parts
            skipped += offer.skipped
            offer.parts.forEach { taken += it.name.lowercase() }
        }
        return Borrowed(parts, skipped)
    }

    /** The drawn parts of [source], the clip [clip], not yet [taken]: all of them, or why it gives none. */
    private fun offer(clip: String, source: SeedSource, target: AseSprite, taken: Set<String>): Borrowed {
        val wanted = source.parts.filter { it.name.lowercase() !in taken }.mapNotNull { part ->
            val frame = part.poses.indexOfFirst { it != null }
            if (frame < 0) null else part to frame
        }
        if (wanted.isEmpty()) return Borrowed.NONE
        val size = source.frames.first().draft
        if (size.width != target.width || size.height != target.height) {
            return skip(clip, "it has another canvas size")
        }
        val parts = wanted.mapNotNull { (part, frame) ->
            val pose = requireNotNull(part.poses[frame])
            val image = matched(pose.image, source, target)
            val under = matched(source.frames[frame].draft, source, target)
            if (image == null || under == null) null else LentPart(part.name, clip, image, under, pose.faded)
        }
        if (parts.size < wanted.size) return skip(clip, "it uses a colour that is not in this clip's palette")
        return Borrowed(parts, emptyList())
    }

    private fun skip(clip: String, reason: String) = Borrowed(emptyList(), listOf(SkippedLender(clip, reason)))

    private fun unreadable(lender: Lender, cause: Exception) =
        SkippedLender(lender.clip, "it cannot be read: ${cause.message}")

    /** [image] of [source] in the palette indices of [target], or null when a colour is missing there. */
    private fun matched(image: IndexedRaster, source: SeedSource, target: AseSprite): IndexedRaster? {
        val empty = target.transparentIndex
        val indices = HashMap<Int, Int>()
        target.palette.forEachIndexed { index, colour -> if (index != empty) indices.putIfAbsent(colour, index) }
        var missing = false
        val result = IndexedRaster.of(image.width, image.height) { x, y ->
            val index = image[x, y]
            if (index == source.transparentIndex) {
                empty
            } else {
                indices[source.palette[index]] ?: empty.also { missing = true }
            }
        }
        return result.takeIf { !missing }
    }
}
