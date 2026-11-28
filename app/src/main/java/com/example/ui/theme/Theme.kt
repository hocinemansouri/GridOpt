package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = OpticalTeal,
    onPrimary = Color.White,
    primaryContainer = OpticalTealContainer,
    onPrimaryContainer = OpticalTealOnContainer,
    secondary = SlateInkSoft,
    onSecondary = Color.White,
    secondaryContainer = PaperElevated,
    onSecondaryContainer = SlateInk,
    tertiary = EmeraldGrade,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOnContainer,
    error = RoseError,
    onError = Color.White,
    errorContainer = RoseContainer,
    onErrorContainer = RoseOnContainer,
    background = PaperCanvas,
    onBackground = SlateInk,
    surface = PaperPure,
    onSurface = SlateInk,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = SlateMuted,
    outline = PaperBorder,
    outlineVariant = Color(0xFFE2E8F0)
)

private val DarkColorScheme = darkColorScheme(
    primary = OpticalTealBright,
    onPrimary = SlateInk,
    primaryContainer = NightTealContainer,
    onPrimaryContainer = OpticalTealContainer,
    secondary = Color(0xFF94A3B8),
    onSecondary = NightCanvas,
    secondaryContainer = NightElevated,
    onSecondaryContainer = NightTextPrimary,
    tertiary = Color(0xFF34D399),
    onTertiary = SlateInk,
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = EmeraldContainer,
    error = Color(0xFFFB7185),
    onError = SlateInk,
    errorContainer = Color(0xFF881337),
    onErrorContainer = RoseContainer,
    background = NightCanvas,
    onBackground = NightTextPrimary,
    surface = NightSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = NightElevated,
    onSurfaceVariant = NightTextMuted,
    outline = NightBorder,
    outlineVariant = Color(0xFF1E293B)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OptiGradeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
