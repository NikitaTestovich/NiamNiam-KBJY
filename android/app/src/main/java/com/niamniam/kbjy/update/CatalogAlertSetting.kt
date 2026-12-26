package com.niamniam.kbjy.update

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CatalogAlertSetting(english: Boolean) {
    val context = LocalContext.current
    val owner = LocalActivity.current as? LifecycleOwner
    val alerts = remember(context) { catalogAlerts(context) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(alerts.enabled) }
    var denied by rememberSaveable { mutableStateOf(false) }
    fun setAlerts(requested: Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                enabled = withContext(NonCancellable + Dispatchers.IO) {
                    if (requested) {
                        val token = alerts.enable()
                        if (token != null) scheduleCatalogCheck(context.applicationContext, token)
                        token != null
                    } else {
                        disableCatalogChecks(context.applicationContext)
                        false
                    }
                }
                if (requested) denied = !enabled
            } finally { saving = false }
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setAlerts(true) else denied = true
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { setAlerts(true) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && alerts.enabled && !canNotifyCatalog(context)) {
                setAlerts(false)
                denied = true
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }

    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("catalog-alerts")
        .toggleable(enabled, enabled = !saving, role = Role.Switch) { checked ->
            when {
                !checked -> setAlerts(false)
                Build.VERSION.SDK_INT >= 33 && !catalogPermissionGranted(context) ->
                    request.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> setAlerts(true)
            }
        }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(if (english) "Notify me about changes" else "Уведомлять об изменениях",
                style = MaterialTheme.typography.titleMedium)
            Text(if (english) "Checks about once a day when online. You decide when to download."
                else "Проверка примерно раз в сутки при наличии интернета. Блюда скачиваются вручную.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = null, enabled = !saving)
    }
    if (denied && !enabled) {
        Text(if (english) "Notifications are off. You can still check manually."
            else "Уведомления отключены. Проверять каталог вручную по-прежнему можно.",
            style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = {
            settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text(if (english) "Notification settings" else "Настройки уведомлений") }
    }
}
