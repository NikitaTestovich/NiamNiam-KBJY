package com.niamniam.kbjy

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BarcodePanelTest {
    @get:Rule val compose = createComposeRule()

    private fun tap(text: String) {
        compose.waitUntil(10_000) { compose.onNodeWithText(text).isDisplayed() }
        compose.onNodeWithText(text).performClick()
    }
    private fun waitFor(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun addReplaceAndRemoveWithoutCameraOrPersistentStorage() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val sample = Food(0, "Test milk", "мл", 45.0, 3.0, 1.0, 6.0)
            val item = sample.copy(id = runBlocking { dao.insertFood(sample) })
            compose.setContent {
                NiamNiamTheme(AppTheme.FOREST) {
                    MyFoodsScreen(listOf(item), english = true, onBack = {}, onNewFood = {},
                        onNewRecipe = {}, onSuggest = {}, database = db)
                }
            }
            tap(item.name)
            waitFor("No linked codes")
            fun type(number: String) {
                waitFor("8, 12 or 13 digits")
                compose.onNodeWithText("8, 12 or 13 digits").performTextReplacement(number)
                waitFor(number)
                // The keyboard can move the dialog between text replacement and a touch.
                val next = compose.onNodeWithText("Continue")
                compose.waitUntil(10_000) { next.isDisplayed() }
                next.performSemanticsAction(SemanticsActions.OnClick)
            }
            fun scan(action: String) {
                compose.onNodeWithText(action).performScrollTo().performClick()
                waitFor("Enter manually")
                compose.onNodeWithText("Enter manually").performScrollTo().performClick()
            }
            scan("Add barcode")
            type("96385075")
            waitFor("Check the number and its last digit.")
            type("96385074")
            tap("Link code")
            waitFor("96385074")
            assertEquals(listOf("96385074"), runBlocking { dao.observeBarcodes(item.id).first() })
            assertEquals(listOf(item.id), runBlocking { dao.observeBarcodeMatches("3850").first() })
            assertEquals(emptyList<Long>(), runBlocking { dao.observeBarcodeMatches("3851").first() })
            scan("Replace")
            type("4006381333931")
            tap("Replace code")
            waitFor("4006381333931")
            assertEquals(emptyList<Long>(), runBlocking { dao.observeBarcodeMatches("3850").first() })
            assertEquals(listOf(item.id), runBlocking { dao.observeBarcodeMatches("3339").first() })
            assertEquals(listOf("4006381333931"), runBlocking { dao.observeBarcodes(item.id).first() })
            tap("Unlink")
            tap("Cancel")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Unlink code").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("4006381333931").assertExists()
            assertEquals(listOf("4006381333931"), runBlocking { dao.observeBarcodes(item.id).first() })
            tap("Unlink")
            tap("Unlink code")
            waitFor("No linked codes")
            assertEquals(emptyList<Long>(), runBlocking { dao.observeBarcodeMatches("3339").first() })
            assertEquals(emptyList<String>(), runBlocking { dao.observeBarcodes(item.id).first() })
        } finally { db.close() }
    }
}
