package com.chesscoachy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Brand palette: dark charcoal surfaces so the board pops, signature green for progress and CTAs. */
object Brand {
    val Background = Color(0xFF262522)
    val Card = Color(0xFF302E2B)
    val CardHigh = Color(0xFF3A3835)
    val Border = Color(0xFF3D3B37)
    val Green = Color(0xFF81B64C)
    val GreenDark = Color(0xFF5D8A35)
    val Red = Color(0xFFFA412D)
    val Gold = Color(0xFFF7C631)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFBABABA)
}

/** Semantic overlay colours: the same colour always means the same thinking step. */
object Coach {
    val Threat = Color(0xFFFA412D)      // R · Reply: opponent's threat
    val Loose = Color(0xFFFF9F43)       // A · Alarms: loose / hanging pieces
    val King = Color(0xFFE056FD)        // A · Alarms: king danger
    val Forcing = Color(0xFF4EA8FF)     // D · Direct: checks, captures, threats
    val Golden = Color(0xFF81B64C)      // A · Activate: golden squares
    val Break = Color(0xFFF7C631)       // A · Activate: pawn breaks
    val Worst = Color(0xFFB388FF)       // A · Activate: worst piece
    val Good = Color(0xFF81B64C)        // best / correct
    val Bad = Color(0xFFFA412D)         // blunder / incorrect
    val Calm = Color(0xFF6EC6FF)
    val Tense = Color(0xFFF7C631)       // hints, streaks, stars
    val Critical = Color(0xFFFA412D)
}

private val scheme = darkColorScheme(
    primary = Brand.Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B4A2C),
    onPrimaryContainer = Color(0xFFE3F2D2),
    secondary = Brand.Gold,
    onSecondary = Color(0xFF2E2200),
    secondaryContainer = Color(0xFF4A3F1C),
    onSecondaryContainer = Color(0xFFFFEDB0),
    tertiary = Color(0xFF8AB4FF),
    onTertiary = Color(0xFF00214F),
    tertiaryContainer = Color(0xFF2C3446),
    onTertiaryContainer = Color(0xFFD7E3FF),
    background = Brand.Background,
    onBackground = Brand.Text,
    surface = Brand.Background,
    onSurface = Brand.Text,
    surfaceVariant = Brand.Card,
    onSurfaceVariant = Brand.TextDim,
    surfaceContainer = Brand.Card,
    surfaceContainerHigh = Brand.CardHigh,
    surfaceContainerHighest = Color(0xFF45423E),
    surfaceContainerLow = Color(0xFF2B2926),
    outline = Brand.Border,
    outlineVariant = Brand.Border,
    error = Brand.Red,
)

private val typography = Typography().let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

val ClockText = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 30.sp)

@Composable
fun CoachyTheme(@Suppress("UNUSED_PARAMETER") dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // Always dark: training sessions happen at night and on the go; dark is easier on the eyes.
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
