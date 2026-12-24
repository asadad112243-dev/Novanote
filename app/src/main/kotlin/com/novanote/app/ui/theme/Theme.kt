package com.novanote.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object NovaColors {
    val Ink = Color(0xFF0E0A09)
    val Cocoa = Color(0xFF2A130C)
    val Rust = Color(0xFF6B2A14)
    val EmberDeep = Color(0xFFFF6A1F)
    val Ember = Color(0xFFFF7A2E)
    val EmberLight = Color(0xFFFF9A4D)
    val Amber = Color(0xFFFFC46B)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB9ADA6)
    val Stroke = Color(0x26FFFFFF)
    val Glass = Color(0x1FFFFFFF)
}

private val NovaFont = FontFamily.SansSerif // swap for Inter / Manrope via res/font when ready

val NovaTypography = Typography(
    displayLarge = TextStyle(fontFamily = NovaFont, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = NovaFont, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = NovaFont, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = NovaFont, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = NovaFont, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = NovaFont, fontSize = 13.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = NovaFont, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = NovaFont, fontSize = 11.sp, lineHeight = 14.sp),
)

private val NovaDarkScheme = darkColorScheme(
    primary = NovaColors.Ember,
    onPrimary = NovaColors.Ink,
    background = NovaColors.Ink,
    onBackground = NovaColors.TextPrimary,
    surface = NovaColors.Cocoa,
    onSurface = NovaColors.TextPrimary,
    onSurfaceVariant = NovaColors.TextSecondary,
    outline = NovaColors.Stroke,
)

/** The design is dark-only, so the scheme is fixed. */
@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NovaDarkScheme, typography = NovaTypography, content = content)
}

/** Warm rust at the top fading to near-black, used behind Home and Chat. */
fun Modifier.novaScreenBackground(): Modifier = this.background(
    Brush.verticalGradient(
        colorStops = arrayOf(
            0f to NovaColors.Rust,
            0.35f to NovaColors.Cocoa,
            1f to NovaColors.Ink,
        ),
    ),
)
