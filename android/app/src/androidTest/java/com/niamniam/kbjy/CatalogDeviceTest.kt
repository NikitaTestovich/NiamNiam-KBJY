package com.niamniam.kbjy

import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.update.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

/** Only invoked explicitly on the isolated 0.73 test installation. */
class CatalogDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager get() = WorkManager.getInstance(context)
    private val notices get() = context.getSystemService(NotificationManager::class.java)
        .activeNotifications.filter { it.notification.channelId == CATALOG_CHANNEL }

    private fun isolated(mode: String) {
        check(context.packageName == "com.niamniam.kbjy.regression073")
        check(InstrumentationRegistry.getArguments().getString("catalogDevice") == mode)
        check(!catalogAlerts(context).enabled)
    }

    private fun jobs() = manager.getWorkInfosForUniqueWork(CATALOG_WORK).get(10, TimeUnit.SECONDS)
        .filterNot { it.state.isFinished }

    private fun stop() {
        disableCatalogChecks(context)
        compose.waitUntil(10_000) { jobs().isEmpty() && notices.isEmpty() }
    }

    @Test @DemoDataCommand fun scheduleBeforeReboot() {
        isolated("reboot")
        check(jobs().isEmpty())
        // A non-existent session guarantees no network access, even if Android runs the job immediately.
        repeat(2) { scheduleCatalogCheck(context, "inactive-reboot-session") }
        compose.waitUntil(10_000) { jobs().size == 1 }
        val id = jobs().single().id.toString()
        check(context.getSharedPreferences("reboot-test", 0).edit().putString("expected", id).commit())
    }

    @Test @DemoDataCommand fun verifyAfterReboot() {
        isolated("reboot")
        try {
            val expected = context.getSharedPreferences("reboot-test", 0).getString("expected", null)
            check(jobs().single().id.toString() == expected)
        } finally {
            stop()
            context.deleteSharedPreferences("reboot-test")
        }
    }

    @Test @DemoDataCommand fun permissionDenied() {
        isolated("offline")
        check(!canNotifyCatalog(context))
        check(catalogAlerts(context).enable() == null)
        check(jobs().isEmpty())
    }

    @Test @DemoDataCommand fun finishInterruptedCheck() {
        check(context.packageName == "com.niamniam.kbjy.regression073")
        check(InstrumentationRegistry.getArguments().getString("catalogDevice") == "cleanup")
        check(!canNotifyCatalog(context))
        stop()
        check(!catalogAlerts(context).enabled)
    }

    @Test @DemoDataCommand fun offlineNotificationLaunch() {
        isolated("offline")
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork == null)
        val alerts = catalogAlerts(context)
        requireNotNull(alerts.enable())
        fun closePreview() {
            compose.waitUntil(12_000) {
                compose.onAllNodesWithText("Подключитесь к интернету", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Connect to the internet", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            val close = if (compose.onAllNodesWithText("Закрыть").fetchSemanticsNodes().isEmpty()) "Close" else "Закрыть"
            compose.onNodeWithText(close).performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText(close).fetchSemanticsNodes().isEmpty() }
        }
        try {
            ActivityScenario.launch<MainActivity>(catalogIntent(context)).use { activity ->
                closePreview()
                activity.onActivity { it.startActivity(catalogIntent(it)) }
                closePreview()
                activity.onActivity { check(!it.isFinishing) }
            }
        } finally { stop() }
    }

    @Test @DemoDataCommand fun toggleTwiceWithoutNetwork() {
        isolated("offline")
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork == null)
        check(canNotifyCatalog(context))
        val alerts = catalogAlerts(context)
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { activity ->
                activity.onActivity { it.setContent { CatalogAlertSetting(false) } }
                val toggle = compose.onNodeWithTag("catalog-alerts")
                repeat(2) {
                    toggle.assertIsOff().performClick()
                    compose.waitUntil(10_000) {
                        alerts.enabled && jobs().size == 1 && isEnabled().matches(toggle.fetchSemanticsNode())
                    }
                    toggle.assertIsOn().performClick()
                    compose.waitUntil(10_000) {
                        !alerts.enabled && jobs().isEmpty() && isEnabled().matches(toggle.fetchSemanticsNode())
                    }
                    toggle.assertIsOff()
                }
            }
        } finally { stop() }
    }

    @Test @DemoDataCommand fun systemNoticeOnEmulator() {
        isolated("offline")
        check(Build.MODEL.contains("sdk", ignoreCase = true))
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork == null)
        val prefs = context.getSharedPreferences(CATALOG_CHANNEL, 0)
        check(notices.isEmpty() && !prefs.contains("notifiedRevision") && !prefs.contains("appliedThrough"))
        val alerts = catalogAlerts(context)
        val food = Food(0, "Test", "g", 70.0, 2.0, 1.0, 12.0)
        val local = AvailableCatalog(CatalogSnapshot(1, listOf(SharedCatalogFood("test", food))),
            listOf(CatalogChange("test", null, food)))
        try {
            val token = requireNotNull(alerts.enable())
            alerts.publish(token, local)
            compose.waitUntil(5_000) { notices.size == 1 }
            val notice = notices.single()
            val pending = notice.notification.contentIntent
            check(pending.creatorPackage == context.packageName)
            if (Build.VERSION.SDK_INT >= 31) check(pending.isActivity && pending.isImmutable)
            check(notice.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)
                .toString() in setOf("Новых: 1 · Исправленных: 0", "New: 1 · Corrected: 0"))
            alerts.publish(token, local)
            check(notices.single().postTime == notice.postTime)
        } finally {
            stop()
            check(prefs.edit().remove("notifiedRevision").commit())
        }
    }

    @Test @DemoDataCommand fun normalRedmiCheck() {
        isolated("live")
        check(Build.MODEL == "M2101K6G")
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork != null) {
            "The phone has no active network"
        }
        check(jobs().isEmpty())
        val dao = DiaryDatabase.get(context).downloadedCatalogDao()
        val before = runBlocking { dao.installed() }
        val alerts = catalogAlerts(context)
        try {
            val token = requireNotNull(alerts.enable())
            scheduleCatalogCheck(context, token)
            val deadline = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(12)
            compose.waitUntil(75_000) {
                jobs().singleOrNull()?.let { job ->
                    job.state == WorkInfo.State.ENQUEUED && (job.nextScheduleTimeMillis > deadline || job.runAttemptCount > 0)
                } == true
            }
            val job = jobs().single()
            val active = notices
            val result = android.os.Bundle().apply {
                putInt("attempt", job.runAttemptCount)
                putLong("next", job.nextScheduleTimeMillis)
                putInt("noticeCount", active.size)
                putLong("installedRevision", runBlocking { dao.revision() } ?: 0L)
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(0, result)
            check(job.runAttemptCount == 0 && job.nextScheduleTimeMillis > deadline)
            check(active.size <= 1)
            if (active.isNotEmpty()) {
                val pending = active.single().notification.contentIntent
                check(pending.creatorPackage == context.packageName)
            }
            check(runBlocking { dao.installed() } == before)
        } finally { stop() }
    }
}
