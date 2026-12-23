package com.niamniam.kbjy.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.niamniam.kbjy.data.DiaryDatabase
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

internal const val CATALOG_WORK = "daily-catalog-check"
internal const val CATALOG_SESSION = "catalog-session"

internal fun scheduleCatalogCheck(context: Context, token: String) {
    val request = PeriodicWorkRequestBuilder<CatalogCheckWorker>(1, TimeUnit.DAYS)
        .setInputData(workDataOf(CATALOG_SESSION to token))
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(CATALOG_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
}

internal fun disableCatalogChecks(context: Context) {
    catalogAlerts(context).disable()
    WorkManager.getInstance(context).cancelUniqueWork(CATALOG_WORK)
}

class CatalogCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = check(catalogAlerts(applicationContext)) {
        CatalogUpdates(DiaryDatabase.get(applicationContext)) { downloadPublicCatalog(applicationContext) }.check()
    }

    internal suspend fun check(alerts: CatalogAlerts, load: suspend () -> AvailableCatalog?): Result {
        val token = inputData.getString(CATALOG_SESSION) ?: return Result.success()
        if (!alerts.active(token)) return Result.success()
        return try {
            val available = load()
            currentCoroutineContext().ensureActive()
            alerts.publish(token, available)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: CatalogTrustException) {
            Result.success()
        } catch (_: IOException) {
            if (runAttemptCount < 2 && alerts.active(token)) Result.retry() else Result.success()
        } catch (_: Exception) {
            // Invalid catalog data or revoked notification access. Wait for the next daily check.
            Result.success()
        }
    }
}
