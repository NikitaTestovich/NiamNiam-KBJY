package com.niamniam.kbjy.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.withTransaction
import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.niamniam.kbjy.profile.RecipeRecord
import com.niamniam.kbjy.profile.RecipeIngredientRecord
import com.niamniam.kbjy.profile.RecipeDao
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "diary_entries")
data class DiaryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val meal: String,
    val name: String,
    val amount: Double,
    val unit: String,
    val calories: Double,
    val protein: Double,
    val fat: Double,
    val carbohydrate: Double,
    val drinkMl: Double = 0.0,
)

@Entity(tableName = "foods")
data class Food(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: String,
    val caloriesPer100: Double,
    val proteinPer100: Double,
    val fatPer100: Double,
    val carbohydratePer100: Double,
    val defaultPortion: Double? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val defaultIsDrink: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "'LEGACY_UNKNOWN'") val source: FoodSource = FoodSource.LEGACY_UNKNOWN,
    val sourceRecordId: String? = null,
)

@Entity(tableName = "food_barcodes")
data class FoodBarcode(@PrimaryKey val code: String, val foodId: Long)

@Entity(tableName = "catalog_barcodes")
internal data class CatalogBarcode(@PrimaryKey val gtin: String, val code: String, val proposalId: String)

internal class DuplicateBarcodeException(val existing: Food) : IllegalStateException("Code already linked")

@Entity(tableName = "downloaded_catalog_foods")
internal data class DownloadedCatalogFood(@PrimaryKey val proposalId: String, val foodId: Long)

data class DailyCaloriesTotal(val date: String, val calories: Double)

@Dao
interface DiaryDao {
    @Query("""
        SELECT name, unit, ROUND(calories * 100.0 / amount, 4) AS kcal100,
               ROUND(protein * 100.0 / amount, 4) AS protein100,
               ROUND(fat * 100.0 / amount, 4) AS fat100,
               ROUND(carbohydrate * 100.0 / amount, 4) AS carbs100, COUNT(*) AS uses
        FROM diary_entries WHERE amount > 0
        GROUP BY name, unit, kcal100, protein100, fat100, carbs100
    """)
    fun observeSearchUsage(): Flow<List<SearchUsage>>

    @Query("SELECT * FROM diary_entries WHERE date = :date ORDER BY id")
    fun observeDay(date: String): Flow<List<DiaryEntry>>

    @Insert
    suspend fun insert(entry: DiaryEntry): Long

    @Insert
    suspend fun insertEntries(entries: List<DiaryEntry>)

    @Update
    suspend fun updateRow(entry: DiaryEntry): Int

    suspend fun update(entry: DiaryEntry) {
        check(updateRow(entry) == 1) { "The diary entry no longer exists" }
    }

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT MAX(date) FROM diary_entries")
    suspend fun latestEntryDate(): String?

    @Query("SELECT * FROM diary_entries WHERE date BETWEEN :start AND :end ORDER BY date, id")
    suspend fun entriesBetween(start: String, end: String): List<DiaryEntry>

    @Query("""
        SELECT date, SUM(calories) AS calories FROM diary_entries
        WHERE date BETWEEN :start AND :end AND meal != 'water'
            AND NOT (drinkMl > 0 AND calories = 0 AND protein = 0 AND fat = 0 AND carbohydrate = 0
                AND LOWER(TRIM(name)) IN ('water', 'вода', 'Вода', 'ВОДА'))
        GROUP BY date ORDER BY date
    """)
    fun observeDailyCalories(start: String, end: String): Flow<List<DailyCaloriesTotal>>

    @Query("SELECT * FROM foods ORDER BY name COLLATE NOCASE")
    fun observeFoods(): Flow<List<Food>>

    @Query("SELECT * FROM foods WHERE id = :id")
    suspend fun findFood(id: Long): Food?

    @Insert
    suspend fun insertFood(food: Food): Long

    @Query("SELECT foods.* FROM foods INNER JOIN food_barcodes ON foods.id = food_barcodes.foodId WHERE food_barcodes.code = :code LIMIT 1")
    suspend fun findByBarcode(code: String): Food?

    @Query("""
        SELECT f.* FROM catalog_barcodes b
        JOIN downloaded_catalog_foods d ON d.proposalId = b.proposalId
        JOIN foods f ON f.id = d.foodId AND f.sourceRecordId = b.proposalId
        WHERE b.gtin = :gtin AND f.source = 'SHARED_CATALOG'
    """)
    suspend fun sharedProduct(gtin: String): Food?

    @Query("""SELECT f.* FROM food_barcodes b JOIN foods f ON f.id = b.foodId
        WHERE length(b.code) IN (8,12,13,14) AND substr('00000000000000' || b.code, -14) = :gtin
        ORDER BY b.code LIMIT 1""")
    suspend fun personalProductByGtin(gtin: String): Food?

    @Transaction
    suspend fun lookupCode(code: String, alternate: String?): Food? {
        findByBarcode(code)?.let { return it }
        alternate?.let { findByBarcode(it) }?.let { return it }
        if (!com.niamniam.kbjy.scanner.validCatalogBarcode(code)) return null
        val gtin = code.padStart(14, '0')
        return personalProductByGtin(gtin) ?: sharedProduct(gtin)
    }

    @Insert
    suspend fun insertBarcode(barcode: FoodBarcode)

    @Query("""
        SELECT foodId FROM food_barcodes WHERE code NOT GLOB '*[^0-9]*' AND instr(code, :digits) > 0
        UNION
        SELECT d.foodId FROM catalog_barcodes b JOIN downloaded_catalog_foods d ON b.proposalId = d.proposalId
        JOIN foods f ON f.id = d.foodId AND f.sourceRecordId = b.proposalId AND f.source = 'SHARED_CATALOG'
        WHERE instr(b.code, :digits) > 0 AND NOT EXISTS (
            SELECT 1 FROM food_barcodes p WHERE length(p.code) IN (8,12,13,14)
            AND substr('00000000000000' || p.code, -14) = b.gtin)
    """)
    fun observeBarcodeMatches(digits: String): Flow<List<Long>>

    @Query("SELECT code FROM food_barcodes WHERE foodId = :foodId ORDER BY code")
    fun observeBarcodes(foodId: Long): Flow<List<String>>

    @Query("SELECT * FROM foods WHERE " + PERSONAL_PRODUCT + " ORDER BY name COLLATE NOCASE")
    fun observePersonalProducts(): Flow<List<Food>>

    @Query("SELECT * FROM foods WHERE id = :id AND " + PERSONAL_PRODUCT)
    suspend fun personalProduct(id: Long): Food?

    @Query("SELECT * FROM food_barcodes WHERE code = :code OR code = :alternate")
    suspend fun barcodeLinks(code: String, alternate: String?): List<FoodBarcode>

    @Query("DELETE FROM food_barcodes WHERE code = :code AND foodId = :foodId")
    suspend fun removeBarcode(foodId: Long, code: String): Int

    @Update
    suspend fun updateFood(food: Food)

    @Query("""
        DELETE FROM foods WHERE id = :id AND id > 0 AND source != 'SHARED_CATALOG'
          AND NOT EXISTS (SELECT 1 FROM downloaded_catalog_foods WHERE foodId = :id)
    """)
    suspend fun deletePersonalFoodRow(id: Long): Int

    @Query("DELETE FROM food_barcodes WHERE foodId = :id")
    suspend fun deleteFoodBarcodes(id: Long)

    @Query("UPDATE favorites SET kind = 'local', recordId = :localId WHERE kind = :source AND recordId = :recordId")
    suspend fun transferFavorite(source: String, recordId: String, localId: String)

    @Transaction
    suspend fun saveNewFoodAndEntry(
        food: Food, entry: DiaryEntry, code: String? = null,
        alternate: String? = code?.let { StarterCatalog.alternateBarcode(it) },
    ) {
        if (code != null) (findByBarcode(code) ?: alternate?.let { findByBarcode(it) })
            ?.let { throw DuplicateBarcodeException(it) }
        val id = insertFood(food)
        // Keep the star and the saved portion on the same card after its first diary entry.
        if (food.id == 0L && food.source != FoodSource.SHARED_CATALOG) {
            food.favoriteKey()?.let { transferFavorite(it.kind, it.recordId, id.toString()) }
        }
        if (code != null) insertBarcode(FoodBarcode(code, id))
        insert(entry)
    }
}

@Entity(tableName = "catalog_state")
internal data class CatalogState(
    @PrimaryKey val id: Int = 1,
    val revision: Long,
    val lastAppliedAtMillis: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "1") val catalogSchema: Int = 1,
)

internal data class CatalogInstallInfo(val downloaded: Int, val lastAppliedAtMillis: Long?)

@Dao
internal interface DownloadedCatalogDao {
    @Query("SELECT catalogSchema FROM catalog_state WHERE id = 1")
    suspend fun schema(): Int?

    @Query("SELECT * FROM catalog_barcodes ORDER BY code")
    suspend fun barcodes(): List<CatalogBarcode>

    @Query("DELETE FROM catalog_barcodes")
    suspend fun clearBarcodes()

    @Insert
    suspend fun insertBarcodes(rows: List<CatalogBarcode>)

    @Query("""
        SELECT COUNT(DISTINCT d.proposalId) AS downloaded,
               (SELECT lastAppliedAtMillis FROM catalog_state WHERE id = 1) AS lastAppliedAtMillis
        FROM downloaded_catalog_foods d
        JOIN foods f ON f.id = d.foodId AND f.sourceRecordId = d.proposalId
        WHERE f.source = 'SHARED_CATALOG'
    """)
    fun observeInstallInfo(): Flow<CatalogInstallInfo>

    @Query("SELECT revision FROM catalog_state WHERE id = 1")
    suspend fun revision(): Long?

    @Query("SELECT lastAppliedAtMillis FROM catalog_state WHERE id = 1")
    suspend fun lastAppliedAtMillis(): Long?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun saveState(state: CatalogState)

    @Query("SELECT foods.* FROM foods JOIN downloaded_catalog_foods d ON foods.id = d.foodId AND foods.sourceRecordId = d.proposalId WHERE foods.source = 'SHARED_CATALOG'")
    suspend fun installed(): List<Food>

    @Query("SELECT foodId FROM downloaded_catalog_foods")
    fun observeDownloadedFoodIds(): Flow<List<Long>>

    @Query("SELECT proposalId FROM downloaded_catalog_foods")
    suspend fun proposalIds(): List<String>

    @Insert
    suspend fun insertDownload(record: DownloadedCatalogFood)
}

@Database(entities = [DiaryEntry::class, Food::class, RecipeRecord::class, RecipeIngredientRecord::class, FoodBarcode::class, DownloadedCatalogFood::class, CatalogState::class, Favorite::class, CatalogBarcode::class], version = 10, exportSchema = false)
abstract class DiaryDatabase : RoomDatabase() {
    abstract fun diaryDao(): DiaryDao
    internal abstract fun favoriteDao(): FavoriteDao
    abstract fun recipeDao(): RecipeDao
    internal abstract fun downloadedCatalogDao(): DownloadedCatalogDao

    internal suspend fun deletePersonalFood(id: Long): Boolean = withTransaction {
        val diary = diaryDao()
        if (diary.deletePersonalFoodRow(id) == 0) return@withTransaction false
        diary.deleteFoodBarcodes(id)
        favoriteDao().remove("local", id.toString())
        val recipes = recipeDao()
        recipes.deleteIngredients(id)
        recipes.deleteRecipe(id)
        true
    }

    companion object {
        @Volatile private var instance: DiaryDatabase? = null
        val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS recipes (foodId INTEGER NOT NULL, cookedWeight REAL NOT NULL, PRIMARY KEY(foodId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS recipe_ingredients (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, recipeFoodId INTEGER NOT NULL, sourceFoodId INTEGER NOT NULL, name TEXT NOT NULL, unit TEXT NOT NULL, caloriesPer100 REAL NOT NULL, proteinPer100 REAL NOT NULL, fatPer100 REAL NOT NULL, carbohydratePer100 REAL NOT NULL, amount REAL NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recipe_ingredients_recipeFoodId ON recipe_ingredients(recipeFoodId)")
            }
        }
        val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS food_barcodes (code TEXT NOT NULL, foodId INTEGER NOT NULL, PRIMARY KEY(code))")
            }
        }
        val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE foods ADD COLUMN defaultPortion REAL")
            }
        }
        val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE foods ADD COLUMN defaultIsDrink INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE foods SET defaultIsDrink = 1 WHERE unit IN ('мл', 'ml')")
            }
        }
        val migration5To6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS downloaded_catalog_foods (proposalId TEXT NOT NULL PRIMARY KEY, foodId INTEGER NOT NULL)")
            }
        }
        val migration6To7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE foods ADD COLUMN source TEXT NOT NULL DEFAULT 'LEGACY_UNKNOWN'")
                db.execSQL("ALTER TABLE foods ADD COLUMN sourceRecordId TEXT")
                db.execSQL("""
                    UPDATE foods
                    SET source = 'SHARED_CATALOG',
                        sourceRecordId = (SELECT proposalId FROM downloaded_catalog_foods WHERE foodId = foods.id)
                    WHERE id IN (SELECT foodId FROM downloaded_catalog_foods GROUP BY foodId HAVING count(*) = 1)
                """.trimIndent())
            }
        }

        val migration7To8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS catalog_state (id INTEGER NOT NULL PRIMARY KEY, revision INTEGER NOT NULL)")
            }
        }

        val migration8To9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog_state ADD COLUMN lastAppliedAtMillis INTEGER")
                db.execSQL("CREATE TABLE favorites (kind TEXT NOT NULL, recordId TEXT NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(kind, recordId))")
            }
        }

        val migration9To10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog_state ADD COLUMN catalogSchema INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE TABLE catalog_barcodes (gtin TEXT NOT NULL PRIMARY KEY, code TEXT NOT NULL, proposalId TEXT NOT NULL)")
            }
        }

        fun get(context: Context): DiaryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                DiaryDatabase::class.java,
                "diary.db",
            ).addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7, migration7To8, migration8To9, migration9To10).build().also { instance = it }
        }
    }
}
