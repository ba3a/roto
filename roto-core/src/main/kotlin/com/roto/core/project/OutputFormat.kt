package com.roto.core.project

import com.roto.core.export.SheetLayout
import com.roto.core.template.PathTemplate
import com.roto.core.template.RelativePath
import com.roto.core.template.TemplateVariable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val DEFAULT_MAX_WIDTH = 2048

/**
 * A file a project asks for beside its published frames. Stored in `roto.json` as an object whose
 * `type` names the kind.
 */
@Serializable
sealed interface OutputFormat {

    /**
     * Where the files go, relative to the project root and without an extension. Clips whose paths
     * expand to the same text share the files.
     */
    val path: PathTemplate

    /**
     * A sprite sheet with its Aseprite-style JSON.
     *
     * @property path where the sheet and its JSON go, without an extension; `{frame}` is not allowed
     * @property layout how the JSON holds the frames
     * @property maxWidth the widest the sheet may be in pixels, though never narrower than one cell
     */
    @Serializable
    @SerialName("sheet")
    data class Sheet(
        override val path: @Serializable(with = PathTemplateSerializer::class) PathTemplate,
        val layout: SheetLayout = SheetLayout.ARRAY,
        val maxWidth: Int = DEFAULT_MAX_WIDTH,
    ) : OutputFormat {
        init {
            requireWholeClips(path)
            require(maxWidth > 0) { "format maxWidth must be positive, was $maxWidth" }
        }
    }

    /**
     * A Godot `SpriteFrames` resource that shows the published frames.
     *
     * @property path where the `.tres` goes, without an extension; `{frame}` is not allowed
     * @property resRoot the folder of the Godot project relative to the project root, where `res://`
     *   starts, or empty when they are the same folder
     */
    @Serializable
    @SerialName("godot-frames")
    data class GodotFrames(
        override val path: @Serializable(with = PathTemplateSerializer::class) PathTemplate,
        val resRoot: String = "",
    ) : OutputFormat {
        init {
            requireWholeClips(path)
            if (resRoot.isNotEmpty()) RelativePath.validate(resRoot, "resRoot")
        }
    }
}

private fun requireWholeClips(path: PathTemplate) {
    require(TemplateVariable.FRAME !in path.variables) {
        "format path '$path' must not use {frame}, as a file holds whole clips"
    }
}
