package com.roto.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.roto.app.help.HelpControl
import com.roto.app.help.Helped
import kotlinx.coroutines.launch
import org.jetbrains.skia.Data
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** The About dialog of [model]: banner, version, links, licence and the details for a bug report. */
@Composable
internal fun AboutDialog(model: AboutModel, dark: Boolean) {
    LaunchedEffect(model) { model.refresh() }
    AlertDialog(
        onDismissRequest = model::close,
        modifier = Modifier.confirmsOnEnter(model::close),
        title = { Banner(dark) },
        text = {
            Column(
                Modifier.width(Size.exportDialog).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.m),
            ) {
                Text("Version ${model.version}", style = MaterialTheme.typography.bodyLarge)
                Text("Turns reference footage into pixel-art drafts for hand polish.")
                AboutActions(model)
                model.message?.let { SelectableMessage(it) }
                SelectionContainer { Text(model.details, style = MaterialTheme.typography.bodySmall) }
                if (model.licenceShown) {
                    SelectionContainer { Text(model.licence, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            Helped(HelpControl.ABOUT_CLOSE) { TextAction("Close", model::close) }
        },
    )
}

/** The logo with the name, from the site's brand files, in the variant for the scheme. */
@Composable
private fun Banner(dark: Boolean) {
    val density = LocalDensity.current
    val name = if (dark) "about/logo-dark.svg" else "about/logo.svg"
    val height = with(density) { Size.banner.roundToPx() }
    val logo = remember(name, height) { svg(name, height) }
    Column(Modifier.width(Size.exportDialog), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(logo, contentDescription = "Roto", modifier = Modifier.height(Size.banner))
    }
}

/** The bundled SVG [name] drawn [height] pixels high, its width following its view box. */
private fun svg(name: String, height: Int): ImageBitmap {
    val bytes = checkNotNull(AboutModel::class.java.getResource("/$name")) { "$name is missing" }.readBytes()
    val document = SVGDOM(Data.makeFromBytes(bytes))
    val root = checkNotNull(document.root)
    val box = checkNotNull(root.viewBox) { "$name has no view box" }
    val width = (height * box.width / box.height).toInt()
    val surface = Surface.makeRasterN32Premul(width, height)
    document.setContainerSize(width.toFloat(), height.toFloat())
    document.render(surface.canvas)
    return surface.makeImageSnapshot().toComposeImageBitmap()
}

@Composable
private fun AboutActions(model: AboutModel) {
    val scope = rememberCoroutineScope()
    val follow: (AboutLink) -> Unit = { scope.launch { model.follow(it) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Helped(HelpControl.ABOUT_WEBSITE) { OutlinedAction("Open website", { follow(AboutLink.WEBSITE) }) }
        Helped(HelpControl.ABOUT_SOURCE) { OutlinedAction("Open source code", { follow(AboutLink.SOURCE) }) }
        Helped(HelpControl.ABOUT_ISSUES) { OutlinedAction("Open issue tracker", { follow(AboutLink.ISSUES) }) }
        Helped(HelpControl.ABOUT_LICENCE) {
            OutlinedAction(if (model.licenceShown) "Hide license" else "Show license", model::toggleLicence)
        }
        Helped(HelpControl.ABOUT_COPY) {
            OutlinedAction("Copy details", {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(model.details), null)
            })
        }
    }
}
