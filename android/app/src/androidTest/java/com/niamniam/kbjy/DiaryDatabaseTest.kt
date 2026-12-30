package com.niamniam.kbjy

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.DownloadedCatalogFood
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodBarcode
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.BarcodeChange
import com.niamniam.kbjy.data.changeBarcode
import com.niamniam.kbjy.profile.RecipeIngredientRecord
import com.niamniam.kbjy.profile.RecipeRecord
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiaryDatabaseTest {
    @Test fun changingOneCodeIsAtomicAndSurvivesReopeningTheDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "links-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, DiaryDatabase::class.java, name).build()
        var db = open()
        try {
            val dao = db.diaryDao()
            val food = Food(0, "Кефир", "мл", 43.0, 3.0, 1.0, 4.0)
            val first = dao.insertFood(food)
            val second = dao.insertFood(food.copy(name = "Молоко"))
            val third = dao.insertFood(food.copy(name = "Йогурт"))
            val entry = DiaryEntry(0, "2026-12-23", "lunch", "Кефир", 100.0, "мл", 43.0, 3.0, 1.0, 4.0)
            val saved = entry.copy(id = dao.insert(entry))
            val ean = "0797589001046"
            val upc = ean.drop(1)
            val old = "96385074"
            val other = "4006381333931"
            assertEquals(BarcodeChange.Saved, db.changeBarcode(first, null, ean))
            assertEquals(BarcodeChange.Saved, db.changeBarcode(second, null, old))
            assertEquals(BarcodeChange.Saved, db.changeBarcode(second, null, other))
            assertEquals(BarcodeChange.AlreadyLinked, db.changeBarcode(second, old, other))
            assertEquals(BarcodeChange.AlreadyLinked, db.changeBarcode(first, null, upc))
            assertEquals(BarcodeChange.Conflict(food.copy(id = first)), db.changeBarcode(second, old, upc))
            assertEquals(listOf(other, old), dao.observeBarcodes(second).first())
            assertEquals(first, dao.lookupCode(upc, ean)?.id)
            assertEquals(BarcodeChange.Saved, db.changeBarcode(third, null, upc, first))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(second, old, upc, first))
            assertEquals(second, dao.findByBarcode(old)?.id)
            assertEquals(BarcodeChange.Saved, db.changeBarcode(second, old, upc, third))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(second, old, null))
            db.close()
            db = open()
            val reopened = db.diaryDao()
            assertEquals(listOf(other, upc), reopened.observeBarcodes(second).first())
            assertEquals(second, reopened.lookupCode(ean, upc)?.id)
            assertNull(reopened.findByBarcode(ean))
            assertNull(reopened.findByBarcode(old))
            assertEquals(BarcodeChange.Saved, db.changeBarcode(second, upc, null))
            assertEquals(listOf(other), reopened.observeBarcodes(second).first())
            assertNull(reopened.lookupCode(upc, ean))
            assertTrue(db.deletePersonalFood(second))
            assertNull(reopened.findByBarcode(other))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(second, null, old))
            assertEquals(listOf(saved), reopened.observeDay(entry.date).first())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun linksAreRestrictedToPersonalProductsAndUnambiguousOwners() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val base = Food(0, "Кефир", "мл", 43.0, 3.0, 1.0, 4.0)
            val shared = dao.insertFood(base.copy(source = FoodSource.SHARED_CATALOG))
            val installed = dao.insertFood(base)
            db.downloadedCatalogDao().insertDownload(DownloadedCatalogFood("proposal", installed))
            val recipe = dao.insertFood(base)
            db.recipeDao().insertRecipe(RecipeRecord(recipe, 100.0))
            val personal = dao.insertFood(base)
            val code = "0797589001046"
            for (id in listOf(shared, installed, recipe, -1L)) {
                assertEquals(BarcodeChange.Stale, db.changeBarcode(id, null, code))
            }
            assertEquals(listOf(personal), dao.observePersonalProducts().first().map { it.id })
            assertEquals(BarcodeChange.Stale, db.changeBarcode(personal, null, " "))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(personal, null, code, shared))
            dao.insertBarcode(FoodBarcode(code, shared))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(personal, null, code, shared))
            dao.insertBarcode(FoodBarcode(code.drop(1), personal))
            assertEquals(BarcodeChange.Stale, db.changeBarcode(personal, null, code))
            assertEquals(shared, dao.findByBarcode(code)?.id)
        } finally { db.close() }
    }

    @Test fun duplicateBarcodeDoesNotOverwriteFood() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val food = Food(0, "Original", "г", 100.0, 4.0, 4.0, 12.0)
            val original = food.copy(id = dao.insertFood(food))
            dao.insertBarcode(FoodBarcode("0797589001046", original.id))
            val entry = DiaryEntry(0, "2026-12-19", "lunch", "New", 100.0, "г", 120.0, 4.0, 4.0, 17.0)
            for (code in listOf("0797589001046", "797589001046")) {
                val conflict = runCatching { dao.saveNewFoodAndEntry(food.copy(name = "New"), entry, code) }.exceptionOrNull()
                assertEquals(original, (conflict as com.niamniam.kbjy.data.DuplicateBarcodeException).existing)
                assertEquals(listOf(original), dao.observeFoods().first())
                assertTrue(dao.observeDay(entry.date).first().isEmpty())
                assertEquals(original, dao.findByBarcode("0797589001046"))
                assertNull(dao.findByBarcode("797589001046"))
            }
        } finally { db.close() }
    }

    @Test
    fun deletingPersonalFoodClearsOwnedDetailsAndKeepsSnapshotsAndSharedFood() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            val recipeDao = db.recipeDao()
            val food = Food(name = "Суп", unit = "г", caloriesPer100 = 60.0, proteinPer100 = 3.0,
                fatPer100 = 2.0, carbohydratePer100 = 7.0)
            val personal = dao.insertFood(food)
            val nested = dao.insertFood(food.copy(name = "Порция супа"))
            val shared = dao.insertFood(food.copy(name = "Из каталога"))
            db.downloadedCatalogDao().insertDownload(DownloadedCatalogFood("proposal", shared))
            dao.insertBarcode(FoodBarcode("123456", personal))
            recipeDao.insertRecipe(RecipeRecord(personal, 300.0))
            val ingredient = RecipeIngredientRecord(recipeFoodId = nested, sourceFoodId = personal,
                name = food.name, unit = food.unit, caloriesPer100 = food.caloriesPer100,
                proteinPer100 = food.proteinPer100, fatPer100 = food.fatPer100,
                carbohydratePer100 = food.carbohydratePer100, amount = 200.0)
            recipeDao.insertIngredients(listOf(ingredient, ingredient.copy(recipeFoodId = personal)))
            val snapshot = DiaryEntry(date = "2026-11-29", meal = "lunch", name = food.name,
                amount = 100.0, unit = "г", calories = 60.0, protein = 3.0, fat = 2.0, carbohydrate = 7.0)
            val snapshotId = dao.insert(snapshot)

            assertFalse(db.deletePersonalFood(shared))
            assertTrue(db.deletePersonalFood(personal))

            assertNotNull(dao.findFood(shared))
            assertNull(dao.findFood(personal))
            assertNull(dao.findByBarcode("123456"))
            assertNull(recipeDao.observeRecipe(personal).first())
            assertTrue(recipeDao.observeIngredients(personal).first().isEmpty())
            val savedIngredient = recipeDao.observeIngredients(nested).first().single()
            assertEquals(ingredient.copy(id = savedIngredient.id), savedIngredient)
            assertEquals(listOf(snapshot.copy(id = snapshotId)), dao.observeDay(snapshot.date).first())
        } finally {
            db.close()
        }
    }
    @Test
    fun migratesV1DiaryAndCatalog() = verifyMigrationFrom(1)

    @Test
    fun migratesV2RecipeComposition() = verifyMigrationFrom(2)

    @Test
    fun migratesV3BarcodeLinks() = verifyMigrationFrom(3)

    @Test
    fun migratesV4PortionsAndDrinkDefaults() = verifyMigrationFrom(4)

    @Test
    fun migratesPublishedV5Database() = verifyMigrationFrom(5)

    @Test
    fun migratesPublishedV6WithoutGuessingOriginsForPersonalFood() = verifyMigrationFrom(6)

    @Test
    fun migratesV7WithSharedFoods() = verifyMigrationFrom(7)

    @Test
    fun migratesV8KeepingRevisionWithoutInventingADate() = verifyMigrationFrom(8)

    @Test fun migratesV9WithoutChangingPersonalCodes() = verifyMigrationFrom(9)

    private fun verifyMigrationFrom(version: Int): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-${version}-${UUID.randomUUID()}.db"
        try {
            val file = context.getDatabasePath(name)
            file.parentFile?.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
                createLegacyFixture(database, version)
            }
            val db = Room.databaseBuilder(context, DiaryDatabase::class.java, name)
                .addMigrations(
                    DiaryDatabase.migration1To2, DiaryDatabase.migration2To3,
                    DiaryDatabase.migration3To4, DiaryDatabase.migration4To5, DiaryDatabase.migration5To6,
                    DiaryDatabase.migration6To7, DiaryDatabase.migration7To8, DiaryDatabase.migration8To9,
                    DiaryDatabase.migration9To10,
                ).build()
            try {
                val diary = db.diaryDao()
                val entries = diary.observeDay("2026-11-20").first()
                assertEquals(listOf(
                    DiaryEntry(1, "2026-11-20", "lunch", "Рис", 150.0, "г", 180.0, 4.0, 1.0, 40.0, 0.0),
                    DiaryEntry(2, "2026-11-20", "snack", "Сок", 250.0, "мл", 100.0, 0.0, 0.0, 25.0, 250.0),
                ), entries)
                assertEquals(10, db.openHelper.readableDatabase.version)
                if (version == 9) {
                    assertEquals(1, db.downloadedCatalogDao().schema())
                    assertEquals(17L, db.downloadedCatalogDao().revision())
                    assertEquals(12345L, db.downloadedCatalogDao().lastAppliedAtMillis())
                }
                assertTrue(db.favoriteDao().observeKeys().first().isEmpty())
                if (version == 8) assertEquals(17L, db.downloadedCatalogDao().revision())
                if (version < 9) assertNull(db.downloadedCatalogDao().lastAppliedAtMillis())
                assertEquals(if (version >= 6) listOf(3L) else emptyList<Long>(),
                    db.downloadedCatalogDao().observeDownloadedFoodIds().first())
                val rice = Food(1, "Рис", "г", 120.0, 2.5, 0.5, 27.0, 150.0.takeIf { version >= 4 })
                val juice = Food(2, "Сок", "мл", 40.0, 0.0, 0.0, 10.0, 250.0.takeIf { version >= 4 }, true)
                val water = Food(3, "Вода", "ml", 0.0, 0.0, 0.0, 0.0, defaultIsDrink = true,
                    source = if (version >= 6) FoodSource.SHARED_CATALOG else FoodSource.LEGACY_UNKNOWN,
                    sourceRecordId = "61e80e2a-8848-4faf-8fec-39292ded534a".takeIf { version >= 6 })
                assertEquals(listOf(rice, juice, water), diary.observeFoods().first().sortedBy { it.id })
                if (version >= 3) assertEquals(juice, diary.findByBarcode("04600000000000"))
                if (version >= 2) {
                    assertEquals(RecipeRecord(1, 300.0), db.recipeDao().observeRecipe(1).first())
                    assertEquals(
                        listOf(RecipeIngredientRecord(1, 1, 3, "Вода", "ml", 0.0, 0.0, 0.0, 0.0, 180.0)),
                        db.recipeDao().observeIngredients(1).first(),
                    )
                }
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createLegacyFixture(db: SQLiteDatabase, version: Int) {
        db.execSQL("""
            CREATE TABLE diary_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, date TEXT NOT NULL,
                meal TEXT NOT NULL, name TEXT NOT NULL, amount REAL NOT NULL, unit TEXT NOT NULL,
                calories REAL NOT NULL, protein REAL NOT NULL, fat REAL NOT NULL, carbohydrate REAL NOT NULL,
                drinkMl REAL NOT NULL)
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE foods (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL,
                unit TEXT NOT NULL, caloriesPer100 REAL NOT NULL, proteinPer100 REAL NOT NULL,
                fatPer100 REAL NOT NULL, carbohydratePer100 REAL NOT NULL)
        """.trimIndent())
        db.execSQL("INSERT INTO diary_entries VALUES (1, '2026-11-20', 'lunch', 'Рис', 150, 'г', 180, 4, 1, 40, 0)")
        db.execSQL("INSERT INTO diary_entries VALUES (2, '2026-11-20', 'snack', 'Сок', 250, 'мл', 100, 0, 0, 25, 250)")
        db.execSQL("INSERT INTO foods VALUES (1, 'Рис', 'г', 120, 2.5, 0.5, 27)")
        db.execSQL("INSERT INTO foods VALUES (2, 'Сок', 'мл', 40, 0, 0, 10)")
        db.execSQL("INSERT INTO foods VALUES (3, 'Вода', 'ml', 0, 0, 0, 0)")
        if (version >= 2) {
            db.execSQL("CREATE TABLE recipes (foodId INTEGER NOT NULL PRIMARY KEY, cookedWeight REAL NOT NULL)")
            db.execSQL("""
                CREATE TABLE recipe_ingredients (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    recipeFoodId INTEGER NOT NULL, sourceFoodId INTEGER NOT NULL, name TEXT NOT NULL,
                    unit TEXT NOT NULL, caloriesPer100 REAL NOT NULL, proteinPer100 REAL NOT NULL,
                    fatPer100 REAL NOT NULL, carbohydratePer100 REAL NOT NULL, amount REAL NOT NULL)
            """.trimIndent())
            db.execSQL("CREATE INDEX index_recipe_ingredients_recipeFoodId ON recipe_ingredients(recipeFoodId)")
            db.execSQL("INSERT INTO recipes VALUES (1, 300)")
            db.execSQL("INSERT INTO recipe_ingredients VALUES (1, 1, 3, 'Вода', 'ml', 0, 0, 0, 0, 180)")
        }
        if (version >= 3) {
            db.execSQL("CREATE TABLE food_barcodes (code TEXT NOT NULL PRIMARY KEY, foodId INTEGER NOT NULL)")
            db.execSQL("INSERT INTO food_barcodes VALUES ('04600000000000', 2)")
        }
        if (version >= 4) {
            db.execSQL("ALTER TABLE foods ADD COLUMN defaultPortion REAL")
            db.execSQL("UPDATE foods SET defaultPortion = 150 WHERE id = 1")
            db.execSQL("UPDATE foods SET defaultPortion = 250 WHERE id = 2")
        }
        if (version >= 5) {
            db.execSQL("ALTER TABLE foods ADD COLUMN defaultIsDrink INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE foods SET defaultIsDrink = 1 WHERE unit IN ('мл', 'ml')")
        }
        if (version >= 6) {
            db.execSQL("CREATE TABLE downloaded_catalog_foods (proposalId TEXT NOT NULL PRIMARY KEY, foodId INTEGER NOT NULL)")
            db.execSQL("INSERT INTO downloaded_catalog_foods VALUES ('61e80e2a-8848-4faf-8fec-39292ded534a', 3)")
        }
        if (version >= 7) {
            db.execSQL("ALTER TABLE foods ADD COLUMN source TEXT NOT NULL DEFAULT 'LEGACY_UNKNOWN'")
            db.execSQL("ALTER TABLE foods ADD COLUMN sourceRecordId TEXT")
            db.execSQL("UPDATE foods SET source = 'SHARED_CATALOG', sourceRecordId = '61e80e2a-8848-4faf-8fec-39292ded534a' WHERE id = 3")
        }
        if (version >= 8) {
            db.execSQL("CREATE TABLE catalog_state (id INTEGER NOT NULL PRIMARY KEY, revision INTEGER NOT NULL)")
            db.execSQL("INSERT INTO catalog_state VALUES (1, 17)")
        }
        if (version >= 9) {
            db.execSQL("ALTER TABLE catalog_state ADD COLUMN lastAppliedAtMillis INTEGER")
            db.execSQL("UPDATE catalog_state SET lastAppliedAtMillis = 12345")
            db.execSQL("CREATE TABLE favorites (kind TEXT NOT NULL, recordId TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(kind, recordId))")
        }
        db.version = version
    }

    @Test
    fun storesFoodAndEntryTogetherAndFindsBarcode() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            DiaryDatabase::class.java,
        ).build()
        try {
            val dao = db.diaryDao()
            val food = Food(name = "Test juice", unit = "ml", caloriesPer100 = 40.0,
                proteinPer100 = 0.0, fatPer100 = 0.0, carbohydratePer100 = 10.0, defaultPortion = 50.0,
                source = FoodSource.OPEN_FOOD_FACTS, sourceRecordId = "4600000000000")
            val entry = DiaryEntry(date = "2026-11-20", meal = "lunch", name = food.name,
                amount = 250.0, unit = "ml", calories = 100.0, protein = 0.0, fat = 0.0,
                carbohydrate = 25.0, drinkMl = 250.0)
            dao.saveNewFoodAndEntry(food, entry, "4600000000000")
            val saved = dao.findByBarcode("4600000000000")
            assertNotNull(saved)
            assertEquals(food, saved!!.copy(id = 0))
            val stored = dao.observeDay("2026-11-20").first()
            assertEquals(1, stored.size)
            assertEquals(250.0, stored.single().drinkMl, 0.0)
            assertEquals(100.0, stored.single().calories, 0.0)
        } finally {
            db.close()
        }
    }
}
