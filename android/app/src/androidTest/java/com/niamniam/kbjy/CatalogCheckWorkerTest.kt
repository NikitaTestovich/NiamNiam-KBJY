package com.niamniam.kbjy

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.update.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CatalogCheckWorkerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = "test-alerts-${UUID.randomUUID()}"
    private val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
    private var allowed = true
    private val shown = mutableListOf<Long>()
    private var dismissed = 0
    private fun alerts() = CatalogAlerts(prefs, { allowed }, { shown.add(it.snapshot.revision) }, { dismissed++ })
    private val alerts = alerts()
    private val food = Food(0, "Суп", "g", 70.0, 2.0, 1.0, 12.0)
    private fun update(revision: Long) = AvailableCatalog(
        CatalogSnapshot(revision, listOf(SharedCatalogFood("id", food))),
        listOf(CatalogChange("id", null, food))
    )
    private fun worker(token: String, attempt: Int = 0) = TestListenableWorkerBuilder<CatalogCheckWorker>(
        context, inputData = workDataOf(CATALOG_SESSION to token), runAttemptCount = attempt
    ).build()

    @After fun cleanup() { context.deleteSharedPreferences(file) }

    @Test fun onlyNotifiesOncePerRevisionAcrossRestarts() = runBlocking {
        assertFalse(alerts.enabled)
        val token = requireNotNull(alerts.enable())
        assertEquals(token, alerts.enable())
        assertEquals(Result.success(), worker(token).check(alerts) { null })
        assertTrue(shown.isEmpty())
        for (revision in listOf(2L, 2L, 1L, 3L)) {
            assertEquals(Result.success(), worker(token).check(alerts()) { update(revision) })
        }
        assertEquals(listOf(2L, 3L), shown)
        val count = dismissed
        alerts.applied(2)
        assertEquals(count, dismissed)
        alerts.applied(3)
        assertEquals(count + 1, dismissed)
        alerts.applied(4)
        worker(token).check(alerts) { update(4) }
        assertEquals(listOf(2L, 3L), shown)
    }

    @Test fun deniedOrDisabledChecksCannotSendEvenAfterReenable() = runBlocking {
        allowed = false
        assertNull(alerts.enable())
        allowed = true
        val token = requireNotNull(alerts.enable())
        worker(token).check(alerts) {
            alerts.disable()
            assertFalse(alerts.enabled)
            assertNotEquals(token, alerts.enable())
            update(2)
        }
        var fetched = false
        worker(token).check(alerts) { fetched = true; update(2) }
        val fresh = requireNotNull(alerts.enable())
        allowed = false
        worker(fresh).check(alerts) { fetched = true; update(2) }
        assertFalse(fetched)
        assertTrue(shown.isEmpty())
        assertTrue(dismissed > 0)
    }

    @Test fun trustFailuresAreNotRetriedAndNetworkRetriesAreBounded() = runBlocking {
        val token = requireNotNull(alerts.enable())
        assertEquals(Result.success(), worker(token).check(alerts) { throw CatalogTrustException() })
        assertEquals(Result.success(), worker(token).check(alerts) { throw IllegalArgumentException() })
        for (attempt in 0..2) {
            val result = worker(token, attempt).check(alerts) { throw IOException() }
            assertEquals(if (attempt < 2) Result.retry() else Result.success(), result)
        }
        val failure = runCatching { worker(token).check(alerts) { throw CancellationException() } }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertTrue(shown.isEmpty())
    }
}
