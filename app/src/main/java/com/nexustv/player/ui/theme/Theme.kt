package com.nexustv.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nexustv.player.domain.model.ThemeMode

@Immutable
data class NexusPalette(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val live: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
) {
    val accentBrush: Brush get() = Brush.linearGradient(listOf(accentStart, accentEnd))
    val glassBrush: Brush get() = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.075f), Color.White.copy(alpha = 0.025f)))
    val glassBorder: Color get() = Color.White.copy(alpha = 0.08f)
}

private val Dark = NexusPalette(
    background = Color(0xFF08090D),
    surface = Color(0xFF111319),
    surfaceRaised = Color(0xFF171A22),
    surfaceHigh = Color(0xFF1F232D),
    outline = Color(0xFF2A2F3A),
    accentStart = Color(0xFF3DD6F5),
    accentEnd = Color(0xFF7B5CFF),
    live = Color(0xFFFF3B5C),
    success = Color(0xFF2ED47A),
    warning = Color(0xFFFFB547),
    error = Color(0xFFFF5470),
    textPrimary = Color(0xFFF3F5FA),
    textSecondary = Color(0xFF9AA3B5),
    textMuted = Color(0xFF5E6678),
)

private val Amoled = Dark.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF0A0B0F),
    surfaceRaised = Color(0xFF111318),
    surfaceHigh = Color(0xFF181B22),
    outline = Color(0xFF22262F),
)

private val Midnight = Dark.copy(
    background = Color(0xFF060A17),
    surface = Color(0xFF0D1428),
    surfaceRaised = Color(0xFF131C35),
    surfaceHigh = Color(0xFF1A2544),
    outline = Color(0xFF263257),
    accentStart = Color(0xFF4FC3FF),
    accentEnd = Color(0xFF3D7BFF),
)

val LocalNexusPalette = staticCompositionLocalOf { Dark }

object NexusTheme {
    val colors: NexusPalette
        @Composable get() = LocalNexusPalette.current
}

private val Sans = FontFamily.SansSerif

private val NexusTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.8.sp),
)

@Composable
fun NexusTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val palette = when (mode) {
        ThemeMode.DARK -> Dark
        ThemeMode.AMOLED -> Amoled
        ThemeMode.MIDNIGHT -> Midnight
    }
    val scheme = darkColorScheme(
        primary = palette.accentStart,
        onPrimary = Color.Black,
        secondary = palette.accentEnd,
        onSecondary = Color.White,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceRaised,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainer = palette.surfaceRaised,
        surfaceContainerHigh = palette.surfaceHigh,
        surfaceContainerLow = palette.surface,
        outline = palette.outline,
        outlineVariant = palette.outline,
        error = palette.error,
    )
    CompositionLocalProvider(LocalNexusPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = NexusTypography, content = content)
    }
}
