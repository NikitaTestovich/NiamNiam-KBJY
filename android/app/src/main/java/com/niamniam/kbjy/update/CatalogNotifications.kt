package com.niamniam.kbjy.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import com.niamniam.kbjy.R
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.ProfileStore
import java.util.UUID

internal const val CATALOG_CHANNEL = "catalog-updates"
private const val NOTICE_ID = 730
private const val NOTIFIED = "notifiedRevision"
private const val APPLIED = "appliedThrough"
private val notificationLock = Any()

// A new token after disable invalidates a request still finishing in the previous session.
internal class CatalogAlerts(
    private val prefs: SharedPreferences,
    private val allowed: () -> Boolean,
    private val post: (AvailableCatalog) -> Unit,
    private val dismiss: () -> Unit,
) {
    val enabled get() = prefs.contains(CATALOG_SESSION)
    fun active(token: String) = prefs.getString(CATALOG_SESSION, null) == token && allowed()

    fun enable(): String? = synchronized(notificationLock) {
        if (!allowed()) return null
        prefs.getString(CATALOG_SESSION, null) ?: UUID.randomUUID().toString().also { token ->
            prefs.edit(commit = true) { putString(CATALOG_SESSION, token) }
        }
    }

    fun disable() = synchronized(notificationLock) {
        // The process may exit as soon as the last job is cancelled.
        prefs.edit(commit = true) { remove(CATALOG_SESSION) }
        dismiss()
    }

    fun publish(token: String, update: AvailableCatalog?): Unit = synchronized(notificationLock) {
        if (!active(token)) return
        if (update == null) {
            dismiss()
            return
        }
        val revision = update.snapshot.revision
        if (revision <= maxOf(prefs.getLong(NOTIFIED, 0), prefs.getLong(APPLIED, 0))) return
        post(update)
        prefs.edit(commit = true) { putLong(NOTIFIED, revision) }
    }

    fun applied(revision: Long) = synchronized(notificationLock) {
        if (revision > prefs.getLong(APPLIED, 0)) prefs.edit { putLong(APPLIED, revision) }
        if (revision >= prefs.getLong(NOTIFIED, 0)) dismiss()
    }
}

internal fun catalogPermissionGranted(context: Context) =
    Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

internal fun canNotifyCatalog(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    return catalogPermissionGranted(context) && manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CATALOG_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

internal fun catalogIntent(context: Context) = Intent()
    .setClassName(context.packageName, "${context.packageName}.CatalogPreview")
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal fun catalogAlerts(context: Context): CatalogAlerts {
    val app = context.applicationContext
    val manager = app.getSystemService(NotificationManager::class.java)
    return CatalogAlerts(app.getSharedPreferences(CATALOG_CHANNEL, Context.MODE_PRIVATE),
        { canNotifyCatalog(app) }, { update ->
            val english = runCatching { ProfileStore(app).load()?.profile?.language }.getOrNull() == AppLanguage.ENGLISH
            val title = if (english) "Dish catalog updates" else "Обновление блюд"
            manager.createNotificationChannel(NotificationChannel(CATALOG_CHANNEL, title, NotificationManager.IMPORTANCE_DEFAULT))
            val text = if (english) "New: ${update.newCount} · Corrected: ${update.changedCount}"
                else "Новых: ${update.newCount} · Исправленных: ${update.changedCount}"
            val open = PendingIntent.getActivity(app, NOTICE_ID, catalogIntent(app),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = NotificationCompat.Builder(app, CATALOG_CHANNEL)
                .setSmallIcon(R.drawable.ic_catalog_notice)
                .setContentTitle(title).setContentText(text)
                .setContentIntent(open).setAutoCancel(true).build()
            if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) throw SecurityException()
            manager.notify(NOTICE_ID, notice)
        }, { manager.cancel(NOTICE_ID) })
}
