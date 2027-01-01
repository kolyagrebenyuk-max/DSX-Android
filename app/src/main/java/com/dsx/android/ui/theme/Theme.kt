package com.dsx.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Authentic PlayStation 5 System UI Palette
val Ps5ObsidianTop = Color(0xFF050812)
val Ps5MidnightMid = Color(0xFF0A1226)
val Ps5DeepNavyBottom = Color(0xFF060B18)

val Ps5GlassFillTop = Color(0xCC161E30)
val Ps5GlassFillBottom = Color(0xB80E1424)
val Ps5GlassElevated = Color(0xD91E2942)
val Ps5GlassBorder = Color(0x2BFFFFFF)
val Ps5FocusWhite = Color(0xFFFFFFFF)

val Ps5Blue = Color(0xFF0070D1)
val Ps5BlueBright = Color(0xFF2E90FF)
val Ps5GlowCyan = Color(0xFF56CCF2)
val Ps5GoldParticle = Color(0xFFE5B567)
val Ps5Amber = Color(0xFFFF9F1C)
val Ps5Success = Color(0xFF2EE59D)
val Ps5Error = Color(0xFFFF5A6E)

val Ps5TextPrimary = Color(0xFFF7F9FC)
val Ps5TextSecondary = Color(0xFF9BA8C2)
val Ps5TextOnWhite = Color(0xFF080E1E)

// Backward-compatible aliases used by components
val DsxBgTop = Ps5ObsidianTop
val DsxBgBottom = Ps5DeepNavyBottom
val DsxBackground = Ps5ObsidianTop
val DsxSurface = Color(0xFF101728)
val DsxSurfaceElevated = Color(0xFF1A243B)
val DsxBorderSubtle = Color(0xFF283450)
val DsxPrimary = Ps5BlueBright
val DsxAccentCyan = Ps5GlowCyan
val DsxAccentPurple = Color(0xFF7B61FF)
val DsxSuccess = Ps5Success
val DsxWarning = Ps5Amber
val DsxError = Ps5Error
val DsxTextPrimary = Ps5TextPrimary
val DsxTextSecondary = Ps5TextSecondary

private val Ps5DarkColorScheme = darkColorScheme(
    primary = Ps5FocusWhite,
    onPrimary = Ps5TextOnWhite,
    secondary = Ps5BlueBright,
    onSecondary = Color.White,
    tertiary = Ps5GlowCyan,
    background = Ps5ObsidianTop,
    onBackground = Ps5TextPrimary,
    surface = Color(0xFF101728),
    onSurface = Ps5TextPrimary,
    surfaceVariant = Color(0xFF1A243B),
    onSurfaceVariant = Ps5TextSecondary,
    outline = Ps5GlassBorder,
    error = Ps5Error
)

@Composable
fun DsxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Ps5DarkColorScheme,
        content = content
    )
}
