package com.roto.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowPlacement as ComposePlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.roto.app.help.HelpLibrary
import com.roto.app.help.HelpModel
import com.roto.app.help.HelpPane
import com.roto.app.help.LocalHelp
import com.roto.app.help.helpPage
import com.roto.core.settings.Appearance
import com.roto.core.settings.SettingsStore
import com.roto.core.settings.WindowSettings
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import javax.swing.UIManager

/** Opens the Roto window. */
fun main() {
    // The folder chooser is Swing's; the system look makes it the platform's familiar dialog.
    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    val model = HomeModel(SettingsStore.default())
    val library = HelpLibrary.bundled()
    val help = HelpModel(library)
    val keys = KeyBindings()
    val about = AboutModel()
    showFromSystemMenu(about)
    application {
        val state = remember { restoredWindowState(model.state.settings.window) }
        val title = model.state.project?.let { "Roto — ${it.config.id}" } ?: "Roto"
        Window(
            onCloseRequest = {
                model.rememberWindow(state.toSettings())
                exitApplication()
            },
            state = state,
            title = title,
            onPreviewKeyEvent = { event ->
                val toggle = event.key == Key.F1 && event.type == KeyEventType.KeyDown
                if (toggle) help.toggle()
                toggle
            },
            onKeyEvent = { event ->
                val action = KeyTable.action(event)
                if (action == KeyAction.Cancel && help.state.open) {
                    help.close()
                    true
                } else {
                    action != null && keys.dispatch(action)
                }
            },
        ) {
            val pickers = remember { SwingPickers(window, model) }
            AppMenuBar(model, pickers, help, about, onExit = ::exitApplication)
            LaunchedEffect(model.screen) { help.screenChanged(model.screen.helpPage()) }
            val dark = when (model.state.settings.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            RotoTheme(dark = dark) {
                CompositionLocalProvider(LocalHelp provides library, LocalKeyBindings provides keys) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxSize()) {
                            Surface(Modifier.weight(1f).fillMaxHeight()) { CurrentScreen(model, pickers) }
                            if (help.state.open) {
                                VerticalDivider()
                                HelpPane(help)
                            }
                        }
                    }
                    if (about.open) AboutDialog(about, dark)
                }
            }
        }
    }
}

/** macOS has its own About item in the application menu; it opens the same dialog. */
private fun showFromSystemMenu(about: AboutModel) {
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_ABOUT)) {
        Desktop.getDesktop().setAboutHandler { about.show() }
    }
}

/** The window state to open with: [saved] placed on the connected screens, or the default on a first run. */
private fun restoredWindowState(saved: WindowSettings?): WindowState {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val screens = environment.screenDevices.map { it.defaultConfiguration.bounds.toScreenBounds() }
    val primary = environment.defaultScreenDevice.defaultConfiguration.bounds.toScreenBounds()
    val placement = WindowPlacement.place(saved, screens, primary)
    return WindowState(
        placement = if (placement.maximised) ComposePlacement.Maximized else ComposePlacement.Floating,
        position = WindowPosition(placement.x.dp, placement.y.dp),
        size = DpSize(placement.width.dp, placement.height.dp),
    )
}

private fun WindowState.toSettings(): WindowSettings {
    val at = position
    return WindowSettings(
        width = size.width.value.toInt().coerceAtLeast(1),
        height = size.height.value.toInt().coerceAtLeast(1),
        x = if (at.isSpecified) at.x.value.toInt() else 0,
        y = if (at.isSpecified) at.y.value.toInt() else 0,
        maximised = placement == ComposePlacement.Maximized,
    )
}

private fun Rectangle.toScreenBounds(): ScreenBounds = ScreenBounds(x, y, width, height)

/** The screen the model is on. */
@Composable
private fun CurrentScreen(model: HomeModel, pickers: Pickers) {
    when (val screen = model.screen) {
        Screen.Home -> HomeScreen(model, pickers)
        is Screen.Trimming -> TrimScreen(screen.model, model::closeClip)
        is Screen.AddingStill -> StillScreen(screen.model, pickers, model::closeClip)
        is Screen.ImportingModel -> ModelImportScreen(screen.model, pickers, model::closeClip)
        is Screen.SettingUp -> ClipSetupScreen(screen.model, pickers, model::closeClip)
        is Screen.Drawing -> DrawScreen(screen.model, model::closeClip)
        is Screen.HandingOff -> HandoffScreen(screen.model, model::closeClip)
        is Screen.Wizard -> WizardScreen(screen.model, pickers, model::closeClip, model::finishWizard)
        is Screen.MakingVariant -> VariantScreen(screen.model, model::closeClip, model::finishVariant)
    }
}
