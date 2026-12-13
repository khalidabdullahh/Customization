package com.customization.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

class LockService : Service() {
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) handleScreenOff()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        if (!registered) {
            ContextCompat.registerReceiver(
                this, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (registered) {
            try { unregisterReceiver(receiver) } catch (_: Exception) {}
            registered = false
        }
        super.onDestroy()
    }

    private fun handleScreenOff() {
        val prefs = LauncherPrefs(this)
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_RINGTONE) return

        if (ourWake) {
            // screen went off after our AOD wake-up: show lock screen for the next wake
            ourWake = false
            if (prefs.lockEnabled) open(LockActivity::class.java)
            return
        }
        if (prefs.aodEnabled) {
            ourWake = true
            open(AodActivity::class.java)
        } else if (prefs.lockEnabled) {
            open(LockActivity::class.java)
        }
    }

    private fun open(cls: Class<*>) {
        try {
            startActivity(
                Intent(this, cls).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            )
        } catch (_: Exception) {}
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("lock", "Lock screen service", NotificationManager.IMPORTANCE_MIN)
        )
        return Notification.Builder(this, "lock")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Custom lock screen active")
            .setOngoing(true)
            .build()
    }

    companion object {
        @Volatile
        var ourWake = false

        fun sync(ctx: Context, prefs: LauncherPrefs) {
            val i = Intent(ctx, LockService::class.java)
            if (prefs.lockEnabled || prefs.aodEnabled) {
                ContextCompat.startForegroundService(ctx, i)
            } else {
                ctx.stopService(i)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = LauncherPrefs(c)
            if (prefs.lockEnabled || prefs.aodEnabled) LockService.sync(c, prefs)
        }
    }
}
