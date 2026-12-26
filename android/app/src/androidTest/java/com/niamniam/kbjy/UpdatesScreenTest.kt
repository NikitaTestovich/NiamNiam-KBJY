package com.niamniam.kbjy

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.CatalogInstallInfo
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import com.niamniam.kbjy.update.AvailableCatalog
import com.niamniam.kbjy.update.CatalogChange
import com.niamniam.kbjy.update.CatalogChangedException
import com.niamniam.kbjy.update.CatalogSnapshot
import com.niamniam.kbjy.update.CatalogUpdateSection
import com.niamniam.kbjy.update.CatalogUpdates
import com.niamniam.kbjy.update.ReleaseCheckResult
import com.niamniam.kbjy.update.SharedCatalogFood
import com.niamniam.kbjy.update.UpdatesScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UpdatesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun catalogAlertsAreOptInAndDoNotReplaceManualCheck() {
        compose.setContent { UpdatesScreen(false, onBack = {}) }
        compose.onNodeWithTag("catalog-alerts").performScrollTo().assertIsOff()
        compose.onNodeWithText("Проверить").performScrollTo().assertIsDisplayed()
    }

    private fun preview(count: Int = 1): AvailableCatalog {
        val cards = List(count) {
            SharedCatalogFood("id-$it", Food(0, "Кефир ${it + 1}", "ml", 54.0, 3.2, 1.0, 8.0))
        }
        return AvailableCatalog(CatalogSnapshot(2, cards), cards.map { CatalogChange(it.id, null, it.food) })
    }

    @Test fun openingAnAlertChecksAgainAndNeverInstallsOnTap() {
        var checks = 0
        var downloads = 0
        val request = mutableStateOf(1)
        compose.setContent {
            if (request.value > 0) key(request.value) {
                CatalogUpdateSection(false, { if (++checks == 1) preview() else null },
                    { ++downloads }, { true }, closeNotification = { request.value = 0 })
            }
        }
        compose.onNodeWithText("Новые").performClick()
        compose.onNodeWithText("Кефир 1").assertExists()
        compose.onNodeWithText("Отмена").performClick()
        compose.runOnIdle { assertEquals(0, request.value); request.value = 2 }
        compose.onNodeWithText("Каталог актуален").assertExists()
        compose.onNodeWithText("Скачать").assertDoesNotExist()
        compose.onNodeWithText("Закрыть").performClick()
        compose.runOnIdle { assertEquals(2, checks); assertEquals(0, downloads) }
    }

    @Test fun cancelAndReopenLargePreviewWithoutDownloading() {
        val update = preview(5000)
        var downloads = 0
        compose.setContent {
            CatalogUpdateSection(true, { update }, { ++downloads }, { true })
        }
        repeat(2) {
            compose.onNodeWithText("Check").performClick()
            compose.onNodeWithText("5000").assertExists()
            compose.onNodeWithText("New").performClick()
            compose.onNodeWithText("Кефир 1").assertIsDisplayed()
            compose.onNodeWithText("Кефир 5000").assertDoesNotExist()
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5000)
            compose.onNodeWithText("Кефир 5000").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Download").assertDoesNotExist()
            compose.runOnIdle { assertEquals(0, downloads) }
        }
    }

    @Test fun changedPreviewShowsBothGroupsAndRequiresANewTapAfterNetworkFailure() {
        val first = preview()
        val old = Food(12, "Суп", "g", 70.0, 2.0, 1.0, 12.0)
        val soup = old.copy(name = "Суп с лапшой", caloriesPer100 = 72.5, fatPer100 = 1.3)
        val second = AvailableCatalog(
            CatalogSnapshot(3, first.snapshot.foods + SharedCatalogFood("soup", soup)),
            first.changes + CatalogChange("soup", old, soup)
        )
        val attempts = mutableListOf<AvailableCatalog>()
        compose.setContent {
            NiamNiamTheme(AppTheme.LIGHT) {
                CatalogUpdateSection(false, { first }, {
                    attempts.add(it)
                    when (attempts.size) {
                        1 -> throw CatalogChangedException(second)
                        2 -> throw java.io.IOException()
                        else -> 2
                    }
                }, { true })
            }
        }
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Исправленные").assertDoesNotExist()
        compose.onNodeWithText("Скачать").performClick()
        compose.onNodeWithText("Каталог изменился", substring = true).assertExists()
        compose.runOnIdle { assertEquals(listOf(first), attempts) }
        compose.onNodeWithText("Новые").performClick()
        compose.onNodeWithText("54 ккал на 100 мл").assertExists()
        compose.onNodeWithText("Новые").performClick()
        compose.onNodeWithText("Кефир 1").assertDoesNotExist()
        compose.onNodeWithText("Исправленные").performClick()
        compose.onNodeWithText("Суп → Суп с лапшой").assertIsDisplayed()
        compose.onNodeWithText("70 → 72,5 ккал на 100 г").assertExists()
        compose.onNodeWithText("Ж 1 → 1,3 г", substring = true).assertExists()
        if (InstrumentationRegistry.getArguments().getString("capturePreview") == "true") {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            check(context.packageName == "com.niamniam.kbjy.regression073")
            val image = compose.onNodeWithTag("diary-sheet").captureToImage().asAndroidBitmap()
            context.openFileOutput("catalog-preview.png", 0).use {
                check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        compose.onNodeWithText("Скачать").performClick()
        compose.onNodeWithText("Не удалось загрузить каталог", substring = true).assertExists()
        compose.onNodeWithText("Скачать").performClick()
        compose.onNodeWithText("Добавлено или обновлено: 2").assertExists()
        compose.runOnIdle { assertEquals(listOf(first, second, second), attempts) }
    }

    @Test fun tinyCorrectionsRemainVisibleAndWithdrawnChangesCloseThePreview() {
        val old = Food(12, "Tea", "ml", 1.0, 0.001, 0.0, 0.1)
        val tea = old.copy(proteinPer100 = 0.002)
        val update = AvailableCatalog(
            CatalogSnapshot(3, listOf(SharedCatalogFood("tea", tea))),
            listOf(CatalogChange("tea", old, tea))
        )
        compose.setContent {
            CatalogUpdateSection(true, { update }, { throw CatalogChangedException(null) }, { true })
        }
        compose.onNodeWithText("Check").performClick()
        compose.onNodeWithText("New").assertDoesNotExist()
        compose.onNodeWithText("Corrected").performClick()
        compose.onNodeWithText("1 kcal per 100 ml").assertExists()
        compose.onNodeWithText("P 0.001 → 0.002 g", substring = true).assertExists()
        compose.onNodeWithText("Download").performClick()
        compose.onNodeWithText("The catalog is up to date").assertExists()
        compose.onNodeWithText("Download").assertDoesNotExist()
    }

    @Test fun leavingWhileCheckingCancelsTheRequest() {
        val visible = mutableStateOf(true)
        var started = false
        var cancelled = false
        compose.setContent {
            if (visible.value) CatalogUpdateSection(false, {
                started = true
                try { kotlinx.coroutines.awaitCancellation() } finally { cancelled = true }
            }, { error("unexpected download") }, { true })
        }
        compose.onNodeWithText("Проверить").performClick()
        compose.runOnIdle { check(started); visible.value = false }
        compose.runOnIdle { check(cancelled) }
        compose.onNodeWithText("Скачать").assertDoesNotExist()
    }

    @Test fun confirmedChangesSurviveDatabaseReopenAndCannotBeAddedTwice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "preview-${java.util.UUID.randomUUID()}.db"
        fun withDatabase(block: (DiaryDatabase) -> Unit) {
            val db = Room.databaseBuilder(context, DiaryDatabase::class.java, name).build()
            try { block(db) } finally { db.close() }
        }
        val body = """{"schemaVersion":1,"revision":2,"cards":[
            {"id":"3f6edd03-b4e0-4765-86fe-56f925e36a96","name":"Суп","unit":"g","kcal":70,"protein":2,"fat":1,"carbs":12}
        ]}"""
        fun awaitText(text: String) {
            compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }
        val active = mutableStateOf<CatalogUpdates?>(null)
        compose.setContent {
            active.value?.let { service ->
                key(service) { CatalogUpdateSection(false, service::check, service::download, { true }) }
            }
        }
        try {
            withDatabase { db ->
                compose.runOnIdle { active.value = CatalogUpdates(db) { body } }
                compose.onNodeWithText("Проверить").performClick()
                awaitText("Скачать")
                compose.onNodeWithText("Отмена").performClick()
                assertEquals(0, runBlocking { db.downloadedCatalogDao().installed().size })
                compose.onNodeWithText("Проверить").performClick()
                awaitText("Скачать")
                compose.onNodeWithText("Скачать").performClick()
                awaitText("Добавлено блюд: 1")
                compose.runOnIdle { active.value = null }
            }
            withDatabase { db ->
                compose.runOnIdle { active.value = CatalogUpdates(db) { body } }
                compose.onNodeWithText("Проверить").performClick()
                awaitText("Каталог актуален")
                compose.onNodeWithText("Скачать").assertDoesNotExist()
                assertEquals(listOf("Суп"), runBlocking { db.downloadedCatalogDao().installed().map { it.name } })
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun offlineCatalogShowsBreakdownAndLastActualChange() {
        val installed = mutableStateOf(CatalogInstallInfo(0, null))
        val english = mutableStateOf(false)
        compose.setContent {
            CatalogUpdateSection(english.value, check = { error("Offline") }, download = { error("Offline") },
                hasNetwork = { false }, builtInCount = 5655, installed = installed.value)
        }
        compose.onNodeWithText("Всего блюд в каталоге: 5655").assertExists()
        compose.onNodeWithText("Встроено: 5655 · Загружено: 0").assertExists()
        compose.onNodeWithText("Нет данных об обновлении").assertExists()
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Подключитесь к интернету и повторите попытку.").assertExists()
        val timestamp = 1_798_000_000_000L
        val day = java.time.Instant.ofEpochMilli(timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        compose.runOnIdle { installed.value = CatalogInstallInfo(2, timestamp) }
        compose.onNodeWithText("Всего блюд в каталоге: 5657").assertExists()
        compose.onNodeWithText("Последнее обновление: " + formatDiaryDate(day, false)).assertExists()
        compose.runOnIdle { english.value = true }
        compose.onNodeWithText("Built-in: 5655 · Downloaded: 2").assertExists()
        compose.onNodeWithText("Last updated: " + formatDiaryDate(day, true)).assertExists()
    }

    @Test fun invalidCatalogSignatureDoesNotOfferDownload() {
        compose.setContent {
            CatalogUpdateSection(false, check = { throw com.niamniam.kbjy.update.CatalogTrustException() },
                download = { error("unexpected download") }, hasNetwork = { true })
        }
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Не удалось подтвердить подпись", substring = true).assertExists()
        compose.onNodeWithText("Скачать").assertDoesNotExist()
    }

    @Test fun offlineCheckExplainsHowToRetry() {
        compose.setContent { UpdatesScreen(false, onBack = {}, check = { ReleaseCheckResult.Offline }) }
        compose.onNodeWithText("Проверить обновления").performClick()
        compose.onNodeWithText("Подключитесь к интернету и повторите попытку.").assertExists()
    }

    @Test fun unavailableReleaseIsReportedWithoutBlockingBack() {
        compose.setContent {
            UpdatesScreen(english = false, onBack = {}, check = { ReleaseCheckResult.NoRelease })
        }
        compose.onNodeWithText("Проверить обновления").performClick()
        compose.onNodeWithText("Опубликованный релиз пока недоступен.").assertExists()
        compose.onNodeWithText("Назад").assertExists()
    }

    @Test fun catalogCheckAndDownloadBothRequireAnExplicitTap() {
        var checks = 0
        var downloads = 0
        val available = preview()
        compose.setContent {
            CatalogUpdateSection(
                english = false,
                check = {
                    checks++
                    if (downloads > 0) null else available
                },
                download = {
                    downloads++
                    1
                },
                hasNetwork = { true },
            )
        }
        compose.runOnIdle {
            assertEquals(0, checks)
            assertEquals(0, downloads)
        }
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Новые").assertExists()
        compose.onNodeWithText("1").assertExists()
        compose.runOnIdle { assertEquals(0, downloads) }
        compose.onNodeWithText("Скачать").performClick()
        compose.onNodeWithText("Добавлено блюд: 1").assertExists()
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Каталог актуален").assertExists()
    }
}
