package com.niamniam.kbjy

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodBarcode
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class FoodDetailsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun sourceUnitAndCodesAreShownOnlyOnTheOpenedCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val sample = Food(0, "Кефир с клубникой / Strawberry kefir", "мл", 54.0, 3.2, 1.0, 8.0, source = FoodSource.LOCAL_LABEL)
            val item = sample.copy(id = runBlocking { db.diaryDao().insertFood(sample) })
            val longCode = "LABEL-" + "1234567890".repeat(6)
            runBlocking {
                for (code in listOf("4006381333931", longCode)) {
                    db.diaryDao().insertBarcode(FoodBarcode(code, item.id))
                }
            }
            val theme = mutableStateOf(AppTheme.LIGHT)
            val language = mutableStateOf(false)
            val capture = InstrumentationRegistry.getArguments().getString("captureCards") == "true"
            compose.setContent {
                key(theme.value, language.value) {
                    NiamNiamTheme(theme.value) {
                        // Keep the barcode below the fold on tall emulators too.
                        Surface(if (capture) Modifier else Modifier.heightIn(max = 460.dp)) {
                            androidx.compose.foundation.layout.Box(Modifier.safeDrawingPadding()) {
                                MyFoodsScreen(listOf(item), english = language.value, onBack = {}, onNewFood = {},
                                    onNewRecipe = {}, onSuggest = {}, database = db)
                            }
                        }
                    }
                }
            }
            for (variant in AppTheme.entries) for (english in listOf(false, true)) {
                compose.runOnIdle { theme.value = variant; language.value = english }
                val from = if (english) "From label" else "По этикетке"
                compose.onNodeWithText(from, substring = true).assertDoesNotExist()
                compose.onNodeWithText(longCode).assertDoesNotExist()
                compose.onNodeWithText(if (english) "Strawberry kefir" else "Кефир с клубникой").performClick()
                compose.onNodeWithText(from, substring = true).assertIsDisplayed()
                compose.onNodeWithText(if (english) "ml" else "мл").assertIsDisplayed()
                val nutrition = compose.onNodeWithText(if (english) "Nutrition per 100 ml" else "Пищевая ценность на 100 мл")
                val heading = if (english) "Barcodes" else "Штрихкоды"
                val barcodes = compose.onNodeWithText(heading)
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText(if (english) "Edit food" else "Изменить продукт")
                        .fetchSemanticsNodes().isNotEmpty()
                }
                nutrition.performScrollTo().assertIsDisplayed()
                // LazyColumn can omit the next item or clip its bounds at the viewport edge.
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(heading))
                barcodes.assertIsDisplayed()
                check(nutrition.getUnclippedBoundsInRoot().bottom <= barcodes.getUnclippedBoundsInRoot().top) {
                    "Nutrition must be above the barcode controls"
                }
                compose.waitUntil(10_000) { compose.onAllNodesWithText(longCode).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(longCode).performScrollTo().assertIsDisplayed()
                if (capture) {
                    check(context.packageName == "com.niamniam.kbjy.regression073")
                    compose.waitForIdle()
                    val image = compose.onRoot().captureToImage().asAndroidBitmap()
                    val suffix = if (english) "en" else "ru"
                    context.openFileOutput("details-${variant.name}-$suffix.png", 0).use {
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
            }
        } finally { db.close() }
    }
}
