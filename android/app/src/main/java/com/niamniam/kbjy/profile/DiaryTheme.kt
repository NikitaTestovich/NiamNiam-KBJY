package com.niamniam.kbjy.profile

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal fun diaryColorScheme(theme: AppTheme) = when (theme) {
    AppTheme.LIGHT -> lightColorScheme(
        primary = Color(0xFF175740), onPrimary = Color.White,
        primaryContainer = Color(0xFFE1F0E4), onPrimaryContainer = Color(0xFF142820),
        secondary = Color(0xFF4B6256), secondaryContainer = Color(0xFFE1F0E4), onSecondaryContainer = Color(0xFF142820),
        background = Color(0xFFF4F7F2), surface = Color(0xFFF4F7F2), onSurface = Color(0xFF142820),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFEEF3EE), surfaceContainerHigh = Color(0xFFE6EFE8), surfaceContainerHighest = Color(0xFFDFE9E1),
        onSurfaceVariant = Color(0xFF4B6256), outline = Color(0xFF63796C), outlineVariant = Color(0xFFD5E0D7),
        tertiaryContainer = Color(0xFFE8F2F6), onTertiaryContainer = Color(0xFF1C5E75), surfaceVariant = Color(0xFFE4EFE7),
        error = Color(0xFFAA2234),
    )
    AppTheme.DARK -> darkColorScheme(
        primary = Color(0xFFCCC0FF), onPrimary = Color(0xFF261456),
        primaryContainer = Color(0xFF443479), onPrimaryContainer = Color(0xFFF0EAFF),
        secondary = Color(0xFFC5C1E2), secondaryContainer = Color(0xFF3B3653), onSecondaryContainer = Color(0xFFECE5FF),
        background = Color(0xFF151421), surface = Color(0xFF151421), onSurface = Color(0xFFF3EFFA),
        surfaceContainerHigh = Color(0xFF26243A), surfaceContainerHighest = Color(0xFF322F48),
        onSurfaceVariant = Color(0xFFCAC4D9), outline = Color(0xFF9C94B1),
        tertiaryContainer = Color(0xFF384F48), surfaceVariant = Color(0xFF38354B),
        error = Color(0xFFFFA9AE),
    )
    AppTheme.FOREST -> lightColorScheme(
        primary = Color(0xFF15543C), onPrimary = Color.White,
        primaryContainer = Color(0xFFBEDDBE), onPrimaryContainer = Color(0xFF103824),
        secondary = Color(0xFF5C5829), secondaryContainer = Color(0xFFE3E3AD), onSecondaryContainer = Color(0xFF373B13),
        background = Color(0xFFE3EDE1), surface = Color(0xFFE3EDE1), onSurface = Color(0xFF15291F),
        surfaceContainerHigh = Color(0xFFCFDFCA), surfaceContainerHighest = Color(0xFFC3D7BE),
        onSurfaceVariant = Color(0xFF3B5143), outline = Color(0xFF5C7462),
        tertiaryContainer = Color(0xFFC3D7AF), surfaceVariant = Color(0xFFDCE5CF),
        error = Color(0xFFA02332),
    )
}

private val diaryShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val diaryTypography = Typography().let {
    it.copy(
        headlineLarge = it.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun NiamNiamTheme(theme: AppTheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = diaryColorScheme(theme), typography = diaryTypography, shapes = diaryShapes, content = content)
}
