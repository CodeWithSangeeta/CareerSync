package com.sangeeta.careersync.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object Space {
    val small = 8.dp
    val medium = 16.dp
    val large = 24.dp
    val section = 32.dp
    val maxContent = 600.dp
}

private val palette = darkColorScheme(
    background = Color(0xFF101827),
    onBackground = Color(0xFFF4F7FA),
    surface = Color(0xFF1C2838),
    surfaceVariant = Color(0xFF233347),
    onSurface = Color(0xFFF4F7FA),
    onSurfaceVariant = Color(0xFFB7C6D5),
    primary = Color(0xFFA9E5D1),
    onPrimary = Color(0xFF102A23),
    primaryContainer = Color(0xFF24473E),
    onPrimaryContainer = Color(0xFFC3F7E4),
    secondaryContainer = Color(0xFF24473E),
    onSecondaryContainer = Color(0xFFC3F7E4),
    outline = Color(0xFF74879A),
    outlineVariant = Color(0xFF40546A),
    error = Color(0xFFFFB6AF),
)

private fun type(size: Int, height: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = FontFamily.SansSerif, fontSize = size.sp, lineHeight = height.sp,
    fontWeight = weight, letterSpacing = tracking.sp,
)

private val typography = Typography(
    displaySmall = type(36, 42, FontWeight.SemiBold, -1.1f),
    headlineMedium = type(28, 35, FontWeight.SemiBold, -.6f),
    titleLarge = type(21, 28, FontWeight.SemiBold),
    titleMedium = type(16, 23, FontWeight.SemiBold),
    bodyLarge = type(16, 25, FontWeight.Normal),
    bodyMedium = type(14, 21, FontWeight.Normal),
    labelLarge = type(14, 20, FontWeight.SemiBold),
    labelMedium = type(12, 17, FontWeight.Medium),
)

@Composable
internal fun CareerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = palette, typography = typography,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
        content = content,
    )
}
