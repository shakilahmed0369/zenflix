package com.zenflix.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalLiteMode = staticCompositionLocalOf { false }
val LocalBottomOverlayPadding = staticCompositionLocalOf { 0.dp }

object ZenflixColors {
    val Background = Color(0xFF06090F)
    val Surface = Color(0xFF0E1420)
    val SurfaceElevated = Color(0xFF172030)
    val SurfaceCard = Color(0xFF111827)
    val Primary = Color(0xFFE50914) // Classic Netflix red accent
    val Secondary = Color(0xFFFEB78D) // Flicx warm amber accent
    val OnSurface = Color(0xFFF5F7FA)
    val OnSurfaceMuted = Color(0xFF9AA4B2)
    val Gold = Color(0xFFF5C518)
    val Green = Color(0xFF4ADE80)
    val Divider = Color(0x22FFFFFF)
}

fun parseHexColorOrDefault(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    val clean = hex.trim().removePrefix("#")
    return runCatching {
        val colorInt = clean.toLong(16)
        when (clean.length) {
            6 -> Color((0xFF000000L or colorInt).toInt())
            8 -> Color(colorInt.toInt())
            else -> fallback
        }
    }.getOrDefault(fallback)
}

private val ZenflixDarkScheme = darkColorScheme(
    primary = ZenflixColors.Primary,
    onPrimary = Color.White,
    secondary = ZenflixColors.Secondary,
    onSecondary = Color.Black,
    background = ZenflixColors.Background,
    onBackground = ZenflixColors.OnSurface,
    surface = ZenflixColors.Surface,
    onSurface = ZenflixColors.OnSurface,
    surfaceVariant = ZenflixColors.SurfaceElevated,
    onSurfaceVariant = ZenflixColors.OnSurfaceMuted
)

@Composable
fun ZenflixTheme(
    isLiteMode: Boolean = false,
    accentColor: Color = ZenflixColors.Primary,
    content: @Composable () -> Unit
) {
    val scheme = ZenflixDarkScheme.copy(primary = accentColor)
    CompositionLocalProvider(LocalLiteMode provides isLiteMode) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}

object ZenflixTypography {
    val RailTitle = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = ZenflixColors.OnSurface
    )
}
