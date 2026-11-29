package com.niamniam.kbjy

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.update.CatalogChangedException
import com.niamniam.kbjy.update.CatalogUpdates
import com.niamniam.kbjy.update.parseCatalogSnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogUpdatesTest {
    private val card = """{"id":"3f6edd03-b4e0-4765-86fe-56f925e36a96","name":"Суп","unit":"g","kcal":70,"protein":2,"fat":1,"carbs":12}"""

    private fun snapshot(cards: String = card, version: Int = 1) =
        """{"schemaVersion":1,"revision":$version,"cards":[$cards]}"""

    @Test
    fun rejectsDuplicatesInvalidNutritionAndFutureSchema() {
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot("$card,$card")) }
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot(card.replace("70", "-70"))) }
        assertThrows(IllegalArgumentException::class.java) { parseCatalogSnapshot(snapshot().replace("schemaVersion\":1", "schemaVersion\":2")) }
    }

    @Test
    fun sharedDishesImportOnceAndDoNotChangeExistingData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val diary = db.diaryDao()
            val personal = Food(name = "Домашнее блюдо", unit = "g", caloriesPer100 = 87.0, proteinPer100 = 3.0,
                fatPer100 = 2.0, carbohydratePer100 = 14.0)
            val personalId = diary.insertFood(personal)
            val date = "2026-11-29"
            val entry = DiaryEntry(date = date, meal = "lunch", name = personal.name, amount = 100.0, unit = "g",
                calories = 87.0, protein = 3.0, fat = 2.0, carbohydrate = 14.0)
            val entryId = diary.insert(entry)
            val client = CatalogUpdates(db) { snapshot() }
            val update = client.check()!!
            assertEquals(1, update.newCount)
            assertEquals(1, client.download(update))
            assertEquals(0, client.download(update))
            assertEquals(null, client.check())
            val sharedId = db.downloadedCatalogDao().observeDownloadedFoodIds().first().single()
            assertEquals("Суп", diary.findFood(sharedId)?.name)
            assertEquals(personal.copy(id = personalId), diary.findFood(personalId))
            assertEquals(entry.copy(id = entryId), diary.observeDay(date).first().single())
        } finally {
            db.close()
        }
    }

    @Test
    fun failedOrChangedDownloadAppliesNothing() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            var body: String? = snapshot()
            val client = CatalogUpdates(db) { body ?: throw java.io.IOException("offline") }
            val update = client.check()!!
            body = null
            assertEquals(true, runCatching { client.download(update) }.exceptionOrNull() is java.io.IOException)
            body = snapshot(version = 2)
            assertEquals(true, runCatching { client.download(update) }.exceptionOrNull() is CatalogChangedException)
            assertEquals(emptyList<Food>(), dao.observeFoods().first())
        } finally {
            db.close()
        }
    }
}
