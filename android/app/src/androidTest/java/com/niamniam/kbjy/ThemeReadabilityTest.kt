package com.niamniam.kbjy

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.diaryColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeReadabilityTest {
    @Test
    fun allThemesKeepSummaryLabelsAndControlsReadable() {
        for (theme in AppTheme.entries) {
            val colors = diaryColorScheme(theme)
            fun check(label: String, foreground: Color, background: Color, minimum: Float = 4.5f) {
                val a = foreground.luminance()
                val b = background.luminance()
                val contrast = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
                assertTrue("$theme $label: $contrast < $minimum", contrast >= minimum)
            }

            check("primary action", colors.onPrimary, colors.primary)
            check("selected tab", colors.onSecondaryContainer, colors.secondaryContainer)
            check("secondary button", colors.primary, colors.surfaceContainerLow)
            check("selected theme outline", colors.primary, colors.primaryContainer, 3f)
            check("background text", colors.onBackground, colors.background)
            check("page text", colors.onSurface, colors.surface)
            check("field value", colors.onSurface, colors.surfaceContainerLow)
            check("field unit", colors.onSurfaceVariant, colors.surfaceContainerLow)
            check("field outline", colors.outline, colors.surfaceContainerLow, 3f)
            check("active date label", colors.onPrimaryContainer, colors.primaryContainer)
            check("water amount", colors.onTertiaryContainer, colors.tertiaryContainer)
            check("calorie overage", colors.onErrorContainer, colors.errorContainer)
            check("macro overage", colors.error, colors.surfaceContainerLow)
            check("delete button", colors.onError, colors.error)
            val card = colors.surfaceContainerHighest
            check("history bar", colors.primary.copy(alpha = HISTORY_BAR_ALPHA).compositeOver(card), card, 3f)
            val selected = colors.primaryContainer.copy(alpha = .55f).compositeOver(card)
            check("selected bar", colors.primary, selected, 3f)
            check("selected date", colors.onPrimaryContainer, selected)
            check("history progress", colors.primary, colors.surfaceContainerHighest, 3f)
            check("history overage progress", colors.error, colors.surfaceContainerHighest, 3f)
        }
    }
}
