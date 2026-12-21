package com.niamniam.kbjy

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.niamniam.kbjy.data.CatalogInstallInfo
import com.niamniam.kbjy.update.AvailableCatalog
import com.niamniam.kbjy.update.CatalogSnapshot
import com.niamniam.kbjy.update.CatalogUpdateSection
import com.niamniam.kbjy.update.ReleaseCheckResult
import com.niamniam.kbjy.update.UpdatesScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UpdatesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun offlineCatalogShowsBreakdownAndLastActualChange() {
        val installed = androidx.compose.runtime.mutableStateOf(CatalogInstallInfo(0, null))
        val english = androidx.compose.runtime.mutableStateOf(false)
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
        val available = AvailableCatalog(CatalogSnapshot(2, emptyList()), 1)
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
        compose.onNodeWithText("Новых блюд: 1").assertExists()
        compose.runOnIdle { assertEquals(0, downloads) }
        compose.onNodeWithText("Скачать").performClick()
        compose.onNodeWithText("Добавлено блюд: 1").assertExists()
        compose.onNodeWithText("Проверить").performClick()
        compose.onNodeWithText("Каталог актуален").assertExists()
    }
}
