package com.customization.launcher

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateOf

data class NotifItem(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String
)

object Notifs {
    val items = mutableStateOf<List<NotifItem>>(emptyList())
    val counts = mutableStateOf<Map<String, Int>>(emptyMap())

    fun update(ctx: Context, list: Array<StatusBarNotification>) {
        val pm = ctx.packageManager
        val shown = list
            .filter { !it.isOngoing && it.packageName != ctx.packageName }
            .filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .sortedByDescending { it.postTime }
        items.value = shown.map { sbn ->
            val ex = sbn.notification.extras
            val appName = try {
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) {
                sbn.packageName
            }
            NotifItem(
                key = sbn.key,
                pkg = sbn.packageName,
                app = appName,
                title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "",
                text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
            )
        }.filter { it.title.isNotBlank() || it.text.isNotBlank() }
        counts.value = items.value.groupingBy { it.pkg }.eachCount()
    }
}

class NotifService : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()

    private fun refresh() {
        try {
            Notifs.update(this, activeNotifications ?: emptyArray())
        } catch (e: Exception) {
        }
    }
}
