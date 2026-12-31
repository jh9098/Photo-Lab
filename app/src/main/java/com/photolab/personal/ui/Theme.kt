package com.photolab.personal.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8AB8FF),
    onPrimary = Color(0xFF08264A),
    primaryContainer = Color(0xFF1C3A63),
    onPrimaryContainer = Color(0xFFD6E5FF),
    secondary = Color(0xFF5FD6C0),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF12463E),
    onSecondaryContainer = Color(0xFFB4F1E5),
    tertiary = Color(0xFFFFC46B),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF523A10),
    onTertiaryContainer = Color(0xFFFFDFAC),
    background = Color(0xFF0A1120),
    onBackground = Color(0xFFE7EEF9),
    surface = Color(0xFF111A2C),
    onSurface = Color(0xFFE7EEF9),
    surfaceVariant = Color(0xFF1B273C),
    onSurfaceVariant = Color(0xFFA9B8CE),
    outline = Color(0xFF38496A),
    outlineVariant = Color(0xFF243450),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF680005),
    errorContainer = Color(0xFF5A1A16),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E62D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0D2B6B),
    secondary = Color(0xFF0F8A78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC9F2E9),
    onSecondaryContainer = Color(0xFF00382F),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFEBC9),
    onTertiaryContainer = Color(0xFF4A2D00),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF101828),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101828),
    surfaceVariant = Color(0xFFEDF1F8),
    onSurfaceVariant = Color(0xFF5A6880),
    outline = Color(0xFFC6D0E0),
    outlineVariant = Color(0xFFE0E7F1),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE1DF),
    onErrorContainer = Color(0xFF7A1512)
)

private val LabShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PhotoLabTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = LabShapes,
        content = content
    )
}

// Accent colors for the result types on light/dark surfaces.
@Composable
fun typeColor(type: String): Color = if (isSystemInDarkTheme()) {
    when (type) {
        "A" -> Color(0xFF7FB2FF)
        "B" -> Color(0xFFFFB45E)
        "V" -> Color(0xFFC4B2FF)
        else -> Color(0xFF4FD6BE)
    }
} else {
    when (type) {
        "A" -> Color(0xFF2E62D9)
        "B" -> Color(0xFFD97706)
        "V" -> Color(0xFF6D4FD8)
        else -> Color(0xFF0F8A78)
    }
}

// Accent colors that stay readable on top of the blue hero gradient in both themes.
fun heroTypeColor(type: String): Color = when (type) {
    "A" -> Color(0xFFB9D5FF)
    "B" -> Color(0xFFFFD08A)
    "V" -> Color(0xFFD9CCFF)
    else -> Color(0xFF8AEBD9)
}
