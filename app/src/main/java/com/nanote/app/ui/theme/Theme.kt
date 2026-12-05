package com.nanote.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ---- Nanote brand palette (Notewise-inspired blue identity) ----
// Light: Primary #2563EB, Container #DBEAFE, Surface #FFFFFF, Border #E2E8F0, BG #F8FAFC
// Dark:  Primary #3B82F6, Surface #1E293B, BG #0F172A, Border #334155
val Brand800 = Color(0xFF1D4ED8)
val Brand700 = Color(0xFF2563EB)
val Brand600 = Color(0xFF3B82F6)
val Brand500 = Color(0xFF60A5FA)
val Brand100 = Color(0xFFDBEAFE)
val Brand50 = Color(0xFFEFF6FF)

private val LightScheme = lightColorScheme(
    primary = Brand700,          // #2563EB
    onPrimary = Color.White,
    primaryContainer = Brand100, // #DBEAFE
    onPrimaryContainer = Color(0xFF1E40AF),
    secondary = Color(0xFF0F172A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0E7490),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF083344),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkScheme = darkColorScheme(
    primary = Brand600,          // #3B82F6
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Brand100,
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF334155),
    onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF22D3EE),
    onTertiary = Color(0xFF083344),
    tertiaryContainer = Color(0xFF155E75),
    onTertiaryContainer = Color(0xFFCFFAFE),
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF263449),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

val NanoteTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
)

/** Primary / container colours per accent (light and dark variants). */
private class Accent(val lightPrimary: Color, val lightContainer: Color, val lightOnContainer: Color,
                     val darkPrimary: Color, val darkContainer: Color, val darkOnContainer: Color) {
    companion object {
        val BLUE = Accent(Brand700, Brand100, Color(0xFF1E40AF), Brand600, Color(0xFF1E3A8A), Brand100)
        val TEAL = Accent(Color(0xFF0F766E), Color(0xCCFBEF), Color(0xFF134E4A), Color(0xFF2DD4BF), Color(0xFF134E4A), Color(0xCCFBEF))
        val VIOLET = Accent(Color(0xFF6D28D9), Color(0xFFEDE9FE), Color(0xFF4C1D95), Color(0xFFA78BFA), Color(0xFF4C1D95), Color(0xFFEDE9FE))
    }
}

@Composable
fun NanoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    accent: com.nanote.app.data.AccentColor = com.nanote.app.data.AccentColor.BLUE,
    content: @Composable () -> Unit
) {
    val a = when (accent) {
        com.nanote.app.data.AccentColor.TEAL -> Accent.TEAL
        com.nanote.app.data.AccentColor.VIOLET -> Accent.VIOLET
        else -> Accent.BLUE
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkScheme.copy(
            primary = a.darkPrimary,
            primaryContainer = a.darkContainer,
            onPrimaryContainer = a.darkOnContainer
        )
        else -> LightScheme.copy(
            primary = a.lightPrimary,
            primaryContainer = a.lightContainer,
            onPrimaryContainer = a.lightOnContainer
        )
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = NanoteTypography,
        content = content
    )
}
