package com.roto.core.handoff

import com.roto.core.ase.AseCodec
import java.nio.file.Files
import java.nio.file.Path

/**
 * Writes a clip's handoff `.ase`, keeping the artist's layers of the file already there by
 * [HandoffMerge]. An existing file that cannot be read — damaged, or saved in a form Roto does not
 * read — fails the write with its reason, and is left exactly as it was: a file that may hold the
 * artist's painting is never overwritten unread.
 */
object HandoffWriter {

    /**
     * Writes the handoff for [render] to [file], keeping the artist's layers of any file already there.
     * Returns what the merge had to say: that it removed a seed layer it could not keep.
     */
    fun write(file: Path, render: HandoffRender): List<String> {
        val existing = if (Files.exists(file)) AseCodec.read(file) else null
        val merged = try {
            HandoffMerge.merge(existing, render)
        } catch (e: IllegalArgumentException) {
            throw HandoffException("$file: ${e.message}", e)
        }
        AseCodec.write(merged.sprite, file)
        return merged.notes
    }
}
