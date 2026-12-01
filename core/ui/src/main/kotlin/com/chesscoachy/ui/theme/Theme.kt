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

/** Semantic overlay colours: the same colour always means the same thinking step. */
object Coach {
    val Threat = Color(0xFFFF5A5F)      // R · Reply: opponent's threat
    val Loose = Color(0xFFFF9F43)       // A · Alarms: loose / hanging pieces
    val King = Color(0xFFE056FD)        // A · Alarms: king danger
    val Forcing = Color(0xFF4EA8FF)     // D · Direct: checks, captures, threats
    val Golden = Color(0xFF3DDC84)      // A · Activate: golden squares
    val Break = Color(0xFFFFC845)       // A · Activate: pawn breaks
    val Worst = Color(0xFFB388FF)       // A · Activate: worst piece
    val Good = Color(0xFF3DDC84)
    val Bad = Color(0xFFFF5A5F)
    val Calm = Color(0xFF6EC6FF)
    val Tense = Color(0xFFFFC845)
    val Critical = Color(0xFFFF5A5F)
}

private val scheme = darkColorScheme(
    primary = Color(0xFF7CDCAA),
    onPrimary = Color(0xFF00281A),
    primaryContainer = Color(0xFF1E3B2E),
    onPrimaryContainer = Color(0xFFB8F5D3),
    secondary = Color(0xFFF2C14E),
    onSecondary = Color(0xFF2E2200),
    secondaryContainer = Color(0xFF3D3214),
    onSecondaryContainer = Color(0xFFFFE6A8),
    tertiary = Color(0xFF8AB4FF),
    onTertiary = Color(0xFF00214F),
    tertiaryContainer = Color(0xFF1C2D4D),
    onTertiaryContainer = Color(0xFFD7E3FF),
    background = Color(0xFF0E1014),
    onBackground = Color(0xFFE6E8EE),
    surface = Color(0xFF14171D),
    onSurface = Color(0xFFE6E8EE),
    surfaceVariant = Color(0xFF1D2129),
    onSurfaceVariant = Color(0xFFB4BAC6),
    surfaceContainer = Color(0xFF181B22),
    surfaceContainerHigh = Color(0xFF1F232B),
    surfaceContainerHighest = Color(0xFF262B34),
    surfaceContainerLow = Color(0xFF15181E),
    outline = Color(0xFF3A404C),
    outlineVariant = Color(0xFF2A2F38),
    error = Color(0xFFFF6B6B),
)

private val typography = Typography().let { t ->
    t.copy(
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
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
