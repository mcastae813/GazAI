package com.gazai.fuel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.gazai.fuel.R

/*
 * "Showroom": light and calm, white panels on a pale green-grey, GazAI's green for what you can tap.
 * How the Material colour roles are used here:
 *   background         behind everything            surface             panels, fields, the bottom bar
 *   primary            links, buttons, chart lines  primaryContainer    quiet chart bars, selected chips
 *   secondaryContainer stand-in for a missing picture, quiet buttons
 *   onSurfaceVariant   secondary text               outline             field borders (3:1 on the panel)
 */
private val Light = lightColorScheme(
    primary = Color(0xFF0B6E4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE0DA),
    onPrimaryContainer = Color(0xFF0A3D2D),
    secondary = Color(0xFF0B6E4F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE6E2),
    onSecondaryContainer = Color(0xFF13231D),
    tertiary = Color(0xFF0B6E4F),
    onTertiary = Color.White,
    background = Color(0xFFF2F5F4),
    onBackground = Color(0xFF13231D),
    surface = Color.White,
    onSurface = Color(0xFF13231D),
    surfaceVariant = Color(0xFFDDE6E2),
    onSurfaceVariant = Color(0xFF52635C),
    surfaceTint = Color.White,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDDE6E2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE6ECE9),
    outline = Color(0xFF7F8F88),
    outlineVariant = Color(0xFFDDE6E2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFBE4E1),
    onErrorContainer = Color(0xFF6E150F),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6FD3A8),
    onPrimary = Color(0xFF00331F),
    primaryContainer = Color(0xFF2C4A3F),
    onPrimaryContainer = Color(0xFFD3EFE2),
    secondary = Color(0xFF6FD3A8),
    onSecondary = Color(0xFF00331F),
    secondaryContainer = Color(0xFF24332D),
    onSecondaryContainer = Color(0xFFE4ECE8),
    tertiary = Color(0xFF6FD3A8),
    onTertiary = Color(0xFF00331F),
    background = Color(0xFF0D1512),
    onBackground = Color(0xFFE4ECE8),
    surface = Color(0xFF17211D),
    onSurface = Color(0xFFE4ECE8),
    surfaceVariant = Color(0xFF24332D),
    onSurfaceVariant = Color(0xFFA3B5AD),
    surfaceTint = Color(0xFF17211D),
    surfaceBright = Color(0xFF24332D),
    surfaceDim = Color(0xFF0D1512),
    surfaceContainerLowest = Color(0xFF0D1512),
    surfaceContainerLow = Color(0xFF17211D),
    surfaceContainer = Color(0xFF17211D),
    surfaceContainerHigh = Color(0xFF1C2823),
    surfaceContainerHighest = Color(0xFF2A3933),
    outline = Color(0xFF71837B),
    outlineVariant = Color(0xFF2A3933),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF5A0B06),
    errorContainer = Color(0xFF4A1C18),
    onErrorContainer = Color(0xFFFFDAD5),
)

/** Albert Sans (SIL Open Font License, see assets/licenses): one variable font file for every weight. */
@OptIn(ExperimentalTextApi::class)
private fun albert(weight: FontWeight) =
    Font(R.font.albert_sans, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val AlbertSans = FontFamily(
    albert(FontWeight.Normal), albert(FontWeight.Medium), albert(FontWeight.SemiBold), albert(FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    TextStyle(fontFamily = AlbertSans, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.em)

private val Type = Typography(
    displayLarge = style(58, 61, FontWeight.Bold, -0.034f), // the one big number on Stats
    displayMedium = style(44, 48, FontWeight.Bold, -0.03f),
    displaySmall = style(36, 40, FontWeight.Bold, -0.02f),
    headlineLarge = style(30, 33, FontWeight.Bold, -0.02f), // name on the large picture
    headlineMedium = style(28, 34, FontWeight.Bold, -0.018f), // screen titles
    headlineSmall = style(24, 30, FontWeight.Bold, -0.015f),
    titleLarge = style(22, 28, FontWeight.Bold, -0.013f), // figures
    titleMedium = style(18, 24, FontWeight.Bold),
    titleSmall = style(16, 22, FontWeight.SemiBold),
    bodyLarge = style(16, 22),
    bodyMedium = style(15, 21),
    bodySmall = style(14, 19),
    labelLarge = style(15, 20, FontWeight.SemiBold),
    labelMedium = style(13, 17),
    labelSmall = style(12, 16),
)

private val Rounded = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp), // fields, buttons
    large = RoundedCornerShape(18.dp), // panels
    extraLarge = RoundedCornerShape(22.dp), // sheets, dialogs
)

/** The app's look. Follows the phone's light or dark setting. */
@Composable
fun GazTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = Rounded, content = content)
}
