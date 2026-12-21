package com.niamniam.kbjy

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.data.*
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FavoriteFoodsTest {
    private inline fun DiaryDatabase.useDatabase(block: (DiaryDatabase) -> Unit) {
        try { block(this) } finally { close() }
    }

    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val soup = Food(1, "Суп / Soup", "г", 40.0, 1.0, 2.0, 5.0, source = FoodSource.LOCAL_RECIPE)

    @Test fun moveFavoritePersistsAfterReopen(): Unit = runBlocking {
        val name = "favorites-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, DiaryDatabase::class.java, name).build()
        val cards = (1L..3L).map { soup.copy(id = it) }
        val (a, b, c) = cards.map { requireNotNull(it.favoriteKey()) }
        try {
            open().useDatabase { db ->
                cards.forEach { db.diaryDao().insertFood(it) }
                val favorites = db.favoriteDao()
                listOf(a, b, c, b).forEach { favorites.setPinned(it, true) }
                assertEquals(listOf(a, b, c), favorites.observeKeys().first())
                favorites.move(c, -2)
                favorites.move(c, -1)
            }
            open().useDatabase { db ->
                val favorites = db.favoriteDao()
                assertEquals(listOf(c, a, b), favorites.observeKeys().first())
                db.diaryDao().updateFood(soup.copy(name = "Щи"))
                assertEquals(listOf(c, a, b), favorites.observeKeys().first())
                assertTrue(db.deletePersonalFood(1))
                assertEquals(listOf(c, b), favorites.observeKeys().first())
                favorites.setPinned(c, false)
                favorites.setPinned(c, true)
                assertEquals(listOf(b, c), favorites.observeKeys().first())
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun firstPortionTransfersTheStarToTheSavedCard(): Unit = runBlocking {
        Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build().useDatabase { db ->
            val card = soup.copy(id = 0, source = FoodSource.USDA_FNDDS, sourceRecordId = "42")
            db.favoriteDao().setPinned(requireNotNull(card.favoriteKey()), true)
            db.diaryDao().saveNewFoodAndEntry(card, DiaryEntry(0, "2026-12-19", "lunch", card.name,
                100.0, "г", 40.0, 1.0, 2.0, 5.0, 0.0))
            val saved = db.diaryDao().observeFoods().first().single()
            assertEquals(listOf(saved.favoriteKey()), db.favoriteDao().observeKeys().first())
        }
    }

    @Test fun sharedCardKeepsFavoriteWhenChangedOrDeletionRefused(): Unit = runBlocking {
        Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build().useDatabase { db ->
            val card = soup.copy(source = FoodSource.SHARED_CATALOG, sourceRecordId = "proposal-2")
            db.diaryDao().insertFood(card)
            val key = requireNotNull(card.favoriteKey())
            db.favoriteDao().setPinned(key, true)
            db.diaryDao().updateFood(card.copy(name = "Борщ"))
            assertFalse(db.deletePersonalFood(card.id))
            assertEquals(listOf(key), db.favoriteDao().observeKeys().first())
        }
    }

    @Test fun singleFavoriteNeedsNoSortingControls() {
        compose.setContent {
            androidx.compose.foundation.lazy.LazyColumn {
                favoriteFoodsSection(listOf(soup), true, true, {}, {}, { _, _ -> }, {})
            }
        }
        compose.onNodeWithText("Soup").assertExists()
        compose.onNodeWithContentDescription("Remove from favorites · Soup").assertExists()
        compose.onNodeWithContentDescription("Up · Soup").assertDoesNotExist()
        compose.onNodeWithContentDescription("Down · Soup").assertDoesNotExist()
    }

    @Test fun favoriteActionsAreIndependentOfOpeningThePortion() {
        val bread = soup.copy(id = 2, name = "Хлеб")
        var selected: Food? = null
        var moved: Pair<FavoriteKey, Int>? = null
        var removed: Food? = null
        compose.setContent {
            val expanded = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            androidx.compose.foundation.lazy.LazyColumn {
                favoriteFoodsSection(listOf(soup, bread), false, expanded.value,
                    { expanded.value = !expanded.value }, { selected = it },
                    { key, delta -> moved = key to delta }, { removed = it })
            }
        }
        compose.onNodeWithText("Избранное", substring = true).performClick()
        compose.onNodeWithContentDescription("Выше · Хлеб").performClick()
        compose.onNodeWithContentDescription("Убрать из избранного · Суп").performClick()
        compose.runOnIdle {
            assertEquals(bread.favoriteKey() to -1, moved)
            assertEquals(soup, removed)
            assertNull(selected)
        }
        compose.onNodeWithText("Суп").performClick()
        compose.runOnIdle { assertEquals(soup, selected) }
    }
}
