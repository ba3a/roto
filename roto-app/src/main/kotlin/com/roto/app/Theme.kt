package com.roto.app

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LIGHT_SCHEME = lightColorScheme(
    primary = Color(0xFF3D5A80),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9E2EE),
    onPrimaryContainer = Color(0xFF1B2A3D),
    secondary = Color(0xFF5E6672),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE1E4E9),
    onSecondaryContainer = Color(0xFF21252B),
    tertiary = Color(0xFF5E6672),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F6F7),
    onBackground = Color(0xFF1B1C1E),
    surface = Color(0xFFF6F6F7),
    onSurface = Color(0xFF1B1C1E),
    surfaceVariant = Color(0xFFE4E5E8),
    onSurfaceVariant = Color(0xFF53565C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F0F2),
    surfaceContainer = Color(0xFFEBEBED),
    surfaceContainerHigh = Color(0xFFE5E5E8),
    surfaceContainerHighest = Color(0xFFDFDFE3),
    outline = Color(0xFF7A7D84),
    outlineVariant = Color(0xFFC8CAD0),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

private val DARK_SCHEME = darkColorScheme(
    primary = Color(0xFFA9C1E3),
    onPrimary = Color(0xFF14233A),
    primaryContainer = Color(0xFF2C405C),
    onPrimaryContainer = Color(0xFFD9E2EE),
    secondary = Color(0xFFB7BDC8),
    onSecondary = Color(0xFF22262C),
    secondaryContainer = Color(0xFF3A3F47),
    onSecondaryContainer = Color(0xFFE1E4E9),
    tertiary = Color(0xFFB7BDC8),
    onTertiary = Color(0xFF22262C),
    background = Color(0xFF1B1C1E),
    onBackground = Color(0xFFE3E3E6),
    surface = Color(0xFF1B1C1E),
    onSurface = Color(0xFFE3E3E6),
    surfaceVariant = Color(0xFF2E3033),
    onSurfaceVariant = Color(0xFFC1C4CA),
    surfaceContainerLowest = Color(0xFF141517),
    surfaceContainerLow = Color(0xFF212224),
    surfaceContainer = Color(0xFF252629),
    surfaceContainerHigh = Color(0xFF2F3033),
    surfaceContainerHighest = Color(0xFF3A3B3E),
    outline = Color(0xFF8B8E95),
    outlineVariant = Color(0xFF45474B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

/** The five type roles the app uses; see `docs/ui-guidelines.md`. */
private val ROTO_TYPOGRAPHY = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
)

/** The scheme for [dark]: neutral and low in saturation, so the artist's colours stand out. */
internal fun rotoColorScheme(dark: Boolean): ColorScheme = if (dark) DARK_SCHEME else LIGHT_SCHEME

/** Roto's Material theme: the light or the dark scheme [dark] picks, and the app's type roles. */
@Composable
fun RotoTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = rotoColorScheme(dark), typography = ROTO_TYPOGRAPHY, content = content)
}

/**
 * The colours drawn over pictures. Each has one style, whatever the screen: a marker or handle,
 * the canvas bounds, the ground line, the lint mark, the draft's backdrop and the player's greys.
 */
internal object Overlay {
    /** Amber stands out from most pictures, and a handle or marker sits on top of any picture. */
    val handle = Color(0xFFFFC107)

    /** The end of the clip, and the canvas bounds. */
    val bounds = Color(0xFF80DEEA)

    /** The ground line. */
    val groundLine = Color(0xFF81C784)

    /** The lint finding's pixel mark. */
    val lintMark = Color(0xFFFF00FF)

    /** The draft's backdrop. */
    val draftBackdrop = Color(0xFF3A3A3A)

    /** The playhead tick and the zone sample dot. */
    val playhead = Color.White

    /** The backdrop of a picture, and of the player. */
    val pictureBackdrop = Color.Black

    /** Text drawn on a picture. */
    val onPicture = Color.White

    /** The scrim over the part of a video outside the trim. */
    val outsideRange = Color.Black.copy(alpha = 0.6f)

    /** The outline of a pixel grid. */
    val gridOutline = Color.Gray

    /** The player's mid grey background. */
    val midGrey = Color(0xFF808080)

    /** The light squares of the player's checker background. */
    val checkerLight = Color(0xFFCCCCCC)

    /** The dark squares of the player's checker background. */
    val checkerDark = Color(0xFF999999)
}
