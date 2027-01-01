package com.movpn.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val AppBg = Color(0xFF070B14)
val AppSurface = Color(0xFF111827)
val AppSurfaceElevated = Color(0xFF1B2436)
val AppBorder = Color(0xFF283548)
val AppPrimary = Color(0xFF10B981)
val AppSecondary = Color(0xFF38BDF8)
val AppWarning = Color(0xFFF59E0B)
val AppDanger = Color(0xFFEF4444)
val AppPurple = Color(0xFFA855F7)
val AppTextPrimary = Color(0xFFF8FAFC)
val AppTextSecondary = Color(0xFF94A3B8)

private val MoVpnDarkColors = darkColorScheme(
    primary = AppPrimary,
    secondary = AppSecondary,
    background = AppBg,
    surface = AppSurface,
    surfaceVariant = AppSurfaceElevated,
    error = AppDanger,
    onPrimary = Color(0xFF042F1E),
    onSecondary = Color(0xFF06202E),
    onBackground = AppTextPrimary,
    onSurface = AppTextPrimary
)

private val MoVpnTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = AppTextPrimary),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppTextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AppTextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, color = AppTextSecondary)
)

@Composable
fun MoVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MoVpnDarkColors,
        typography = MoVpnTypography,
        content = content
    )
}
