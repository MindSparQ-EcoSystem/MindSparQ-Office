package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val MindSparqLightColorScheme = lightColorScheme(
    primary = SapphirePrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0ECFF),
    onPrimaryContainer = Color(0xFF0F2D6B),
    secondary = SparkCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F3FA),
    onSecondaryContainer = Color(0xFF0C4A5E),
    tertiary = AiIndigo,
    onTertiary = Color.White,
    tertiaryContainer = AiIndigoBg,
    onTertiaryContainer = Color(0xFF3B1278),
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFFDCE4F0),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = PdfCrimson,
    onError = Color.White,
    errorContainer = PdfCrimsonBg,
    onErrorContainer = Color(0xFF771D1D)
)

private val MindSparqDarkColorScheme = darkColorScheme(
    primary = SapphireDark,
    onPrimary = Color(0xFF061E45),
    primaryContainer = Color(0xFF173A7A),
    onPrimaryContainer = Color(0xFFDCEBFF),
    secondary = SparkCyanLight,
    onSecondary = Color(0xFF042B3E),
    secondaryContainer = Color(0xFF12465D),
    onSecondaryContainer = Color(0xFFCFF2FC),
    tertiary = Color(0xFFC4B5FD),
    onTertiary = Color(0xFF281054),
    tertiaryContainer = Color(0xFF421C85),
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF070B13),
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = Color(0xFF27364F),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

val MindSparqShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MindSparqTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MindSparqDarkColorScheme else MindSparqLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MindSparqTypography,
        shapes = MindSparqShapes,
        content = content
    )
}
