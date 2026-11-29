package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = NocCyan400,
    onPrimary = NocNavy950,
    primaryContainer = NocCyan700,
    onPrimaryContainer = NocCyan100,
    secondary = NocBlue400,
    onSecondary = NocNavy950,
    secondaryContainer = NocSlate700,
    onSecondaryContainer = NocTextLight,
    tertiary = NocAmber400,
    onTertiary = NocNavy950,
    background = NocNavy900,
    onBackground = NocTextLight,
    surface = NocSlate850,
    onSurface = NocTextLight,
    surfaceVariant = NocSlate800,
    onSurfaceVariant = NocTextMutedDark,
    outline = NocBorderDark,
    outlineVariant = NocSlate700,
    error = NocRed400,
    onError = NocNavy950
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = NocBlue700,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightTextPrimary,
    tertiary = NocAmber700,
    onTertiary = Color.White,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = NocRed600,
    onError = Color.White
)

val ToolkitShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ToolkitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ToolkitShapes,
        content = content
    )
}
