package com.niamniam.kbjy.profile

import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
        primaryContainer = Color(0xFFE1F3EA), onPrimaryContainer = Color(0xFF142820),
        secondary = Color(0xFF4B6256), onSecondary = Color.White,
        secondaryContainer = Color(0xFFE1F3EA), onSecondaryContainer = Color(0xFF142820),
        background = Color(0xFFF6F7FA), surface = Color(0xFFF6F7FA), onSurface = Color(0xFF142820),
        onBackground = Color(0xFF142820),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xFFF0F2F5), surfaceContainerHigh = Color(0xFFE9EDF2), surfaceContainerHighest = Color(0xFFDFE6EA),
        onSurfaceVariant = Color(0xFF4B6256), outline = Color(0xFF63756E), outlineVariant = Color(0xFFC8D1D1),
        tertiaryContainer = Color(0xFFE8F2F6), onTertiaryContainer = Color(0xFF1C5E75),
        surfaceVariant = Color(0xFFE4EFE7), surfaceTint = Color(0xFF175740),
        error = Color(0xFFAA2234), onError = Color.White,
        errorContainer = Color(0xFFFBE2E5), onErrorContainer = Color(0xFF6E1425),
    )
    AppTheme.DARK -> darkColorScheme(
        primary = Color(0xFFCCC0FF), onPrimary = Color(0xFF261456),
        primaryContainer = Color(0xFF443479), onPrimaryContainer = Color(0xFFF0EAFF),
        secondary = Color(0xFFC5C1E2), onSecondary = Color(0xFF2E2945),
        secondaryContainer = Color(0xFF3B3653), onSecondaryContainer = Color(0xFFECE5FF),
        background = Color(0xFF151421), surface = Color(0xFF151421), onSurface = Color(0xFFF3EFFA),
        onBackground = Color(0xFFF3EFFA),
        surfaceContainerLowest = Color(0xFF100F1B), surfaceContainerLow = Color(0xFF1E1C2D),
        surfaceContainer = Color(0xFF232138), surfaceContainerHigh = Color(0xFF2A2740), surfaceContainerHighest = Color(0xFF36324D),
        onSurfaceVariant = Color(0xFFCAC4D9), outline = Color(0xFF9389AB), outlineVariant = Color(0xFF514963),
        tertiaryContainer = Color(0xFF163D4B), onTertiaryContainer = Color(0xFFA8DDF0),
        surfaceVariant = Color(0xFF38354B), surfaceTint = Color(0xFFCCC0FF),
        error = Color(0xFFFFA9AE), onError = Color(0xFF561C26),
        errorContainer = Color(0xFF572630), onErrorContainer = Color(0xFFFFD9DC),
    )
    AppTheme.FOREST -> darkColorScheme(
        primary = Color(0xFFFFCF7A), onPrimary = Color(0xFF382500),
        primaryContainer = Color(0xFF3E5238), onPrimaryContainer = Color(0xFFFFF2D7),
        secondary = Color(0xFFA4DDAC), onSecondary = Color(0xFF123322),
        secondaryContainer = Color(0xFF285442), onSecondaryContainer = Color(0xFFD5FBE2),
        background = Color(0xFF0B241E), surface = Color(0xFF0B241E), onSurface = Color(0xFFF0F8EC),
        onBackground = Color(0xFFF0F8EC),
        surfaceContainerLowest = Color(0xFF071C17), surfaceContainerLow = Color(0xFF14332A),
        surfaceContainer = Color(0xFF193C31), surfaceContainerHigh = Color(0xFF204438), surfaceContainerHighest = Color(0xFF2B5144),
        onSurfaceVariant = Color(0xFFC1D7CA), outline = Color(0xFF88AB9B), outlineVariant = Color(0xFF45695A),
        tertiaryContainer = Color(0xFF123E42), onTertiaryContainer = Color(0xFFB5EFF1),
        surfaceVariant = Color(0xFF244A3C), surfaceTint = Color(0xFFFFCF7A),
        error = Color(0xFFFFB3AD), onError = Color(0xFF521219),
        errorContainer = Color(0xFF642C2E), onErrorContainer = Color(0xFFFFE3DC),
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

@Composable
internal fun ThemePreview(theme: AppTheme, modifier: Modifier) {
    val palette = diaryColorScheme(theme)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun block(x: Float, y: Float, width: Float, height: Float, color: Color) {
            drawRoundRect(color, Offset(w * x, h * y), Size(w * width, h * height), CornerRadius(3.dp.toPx()))
        }
        block(0f, 0f, 1f, 1f, palette.surface)
        block(.08f, .10f, .84f, .38f, palette.primaryContainer)
        block(.15f, .19f, .35f, .08f, palette.onPrimaryContainer)
        block(.15f, .34f, .69f, .052f, palette.surfaceContainerHighest)
        block(.15f, .34f, .46f, .052f, palette.primary)
        block(.08f, .54f, .84f, .14f, palette.tertiaryContainer)
        block(.08f, .76f, .84f, .15f, palette.primary)
    }
}
