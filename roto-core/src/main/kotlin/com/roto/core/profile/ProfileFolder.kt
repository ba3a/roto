package com.roto.core.profile

import com.roto.core.template.RelativePath
import com.roto.core.template.SafeName
import java.nio.file.Path

/**
 * The layout of one profile's folder in the library:
 *
 * - `profile.json` — the [Profile];
 * - `sources/` — the original videos and photos, never modified;
 * - `cache/` — stage outputs, always regenerable from sources plus parameters, safe to delete;
 * - `handoff/` — one `<action>_<facing>.ase` per clip, the file the artist paints in;
 * - `exports/` — animated files exported to share, regenerable like `cache/`, safe to delete;
 * - `models/` — one `<action>_<facing>/` folder per imported model clip.
 *
 * @property path the profile's folder, `<library>/<project id>/<profile id>`
 */
class ProfileFolder(val path: Path) {

    /** The profile's `profile.json`. */
    val profileFile: Path get() = path.resolve(ProfileCodec.fileName)

    /** The folder holding the original videos and photos. */
    val sourcesFolder: Path get() = path.resolve(SOURCES)

    /** The folder holding stage outputs. */
    val cacheFolder: Path get() = path.resolve(CACHE)

    /** The folder holding one `.ase` per clip. */
    val handoffFolder: Path get() = path.resolve(HANDOFF)

    /** The folder holding the exported animations. */
    val exportsFolder: Path get() = path.resolve(EXPORTS)

    /** The folder holding one folder per imported model clip. */
    val modelsFolder: Path get() = path.resolve(MODELS)

    /** The folder of the model clip called [key], `<action>_<facing>`. */
    fun modelFolder(key: String): Path {
        SafeName.validate(key, "model key")
        return modelsFolder.resolve(key)
    }

    /** The video or photo [clip] was cut from. */
    fun sourceFile(clip: Clip): Path = sourceFile(clip.source)

    /** The video or photo called [source] among the sources. */
    fun sourceFile(source: String): Path = RelativePath.resolve(sourcesFolder, source, "source")

    /** The `.ase` the artist paints [clip] in. */
    fun handoffFile(clip: Clip): Path = handoffFolder.resolve("${clip.id}.ase")

    private companion object {
        const val SOURCES = "sources"
        const val CACHE = "cache"
        const val HANDOFF = "handoff"
        const val EXPORTS = "exports"
        const val MODELS = "models"
    }
}
