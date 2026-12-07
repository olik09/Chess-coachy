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
    val Border = Color(0xFF55524D)
    val Green = Color(0xFF81B64C)
    val GreenDark = Color(0xFF5D8A35)
    val Red = Color(0xFFFA412D)
    val Gold = Color(0xFFF7C631)
    val Text = Color(0xFFFFFFFF)
    /** Secondary text: bright enough to read comfortably on the dark cards. */
    val TextDim = Color(0xFFDDDBD6)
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
    onPrimaryContainer = Color.White,
    secondary = Brand.Gold,
    onSecondary = Color(0xFF2E2200),
    secondaryContainer = Color(0xFF5C4A12),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF8AB4FF),
    onTertiary = Color(0xFF00214F),
    tertiaryContainer = Color(0xFF2C3446),
    onTertiaryContainer = Color.White,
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

/** Larger than Material's defaults (body 14 → 16 sp, labels 11–12 → 13–14 sp) for easy reading on a phone. */
private val typography = Typography().let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = t.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        bodyMedium = t.bodyMedium.copy(fontSize = 16.sp, lineHeight = 23.sp),
        bodySmall = t.bodySmall.copy(fontSize = 14.5.sp, lineHeight = 20.sp),
        labelLarge = t.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    )
}

val ClockText = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 30.sp)

@Composable
fun CoachyTheme(@Suppress("UNUSED_PARAMETER") dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // Always dark: training sessions happen at night and on the go; dark is easier on the eyes.
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
