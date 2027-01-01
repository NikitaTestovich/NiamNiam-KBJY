package com.niamniam.kbjy

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class FluidRiverTest {
    @get:Rule val compose = createComposeRule()

    @Test fun riverUsesDefaultAndCustomTargetsAndKeepsActualTotalVisible() {
        val consumed = mutableStateOf(500.0)
        val target = mutableStateOf<Double?>(null)
        compose.setContent { FluidRiver(consumed.value, target.value, english = false) }
        compose.onNodeWithText("Жидкость: 500 / 2000 мл").assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(0.25f, 0f..1f))).assertExists()
        compose.runOnIdle { target.value = 800.0; consumed.value = 1000.0 }
        compose.onNodeWithText("Жидкость: 1000 / 800 мл").assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
            ProgressBarRangeInfo(1f, 0f..1f))).assertExists()
    }

    @Test fun expandedDrinkShowsRemainingVolumeWithoutNegativeAmounts() {
        val consumed = mutableStateOf(1800.0)
        compose.setContent { FluidRiver(consumed.value, null, english = false, compact = true, expanded = true) }
        compose.onNodeWithText("Осталось 200 мл").assertExists()
        compose.runOnIdle { consumed.value = 2000.0 }
        compose.onNodeWithText("Цель достигнута").assertExists()
        compose.runOnIdle { consumed.value = 2200.0 }
        compose.onNodeWithText("Сверх цели 200 мл").assertExists()
    }

    @Test fun forestChannelsFillAsFluidIsLogged() {
        val consumed = mutableStateOf(0.0)
        compose.setContent { FluidRiver(consumed.value, null, english = false) }
        fun hasWaterFill(progress: Float): Boolean {
            val image = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(progress, 0f..1f))).captureToImage().toPixelMap()
            return (0 until image.height step 3).any { y ->
                (0 until image.width step 3).any { x -> image[x, y] == Color(0xFF087E99) }
            }
        }
        assertFalse(hasWaterFill(0f))
        compose.runOnIdle { consumed.value = 1280.0 }
        assertTrue(hasWaterFill(0.64f))
    }
}
