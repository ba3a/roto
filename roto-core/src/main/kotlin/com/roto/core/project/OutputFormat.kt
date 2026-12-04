package com.roto.core.project

import com.roto.core.export.SheetLayout
import com.roto.core.template.PathTemplate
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
            require(TemplateVariable.FRAME !in path.variables) {
                "format path '$path' must not use {frame}, as a file holds whole clips"
            }
            require(maxWidth > 0) { "format maxWidth must be positive, was $maxWidth" }
        }
    }
}
