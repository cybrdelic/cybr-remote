package com.cybrdelic.antigravity

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.cybrdelic.antigravity.core.model.BridgeEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lightweight foreground monitor service observing `/api/events` SSE for background
 * turn completion and permission/input alerts.
 */
class BridgeMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sseJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        startForeground(NOTIF_ID_ONGOING, buildOngoingNotification("Connected to CybrRemote Bridge"))
        val app = application as? CybrApplication ?: return

        sseJob = serviceScope.launch {
            app.container.conversationRepository.observeEvents().collect { ev ->
                val prefs = app.container.settingsRepository.preferences.first()
                if (!prefs.notifyOnComplete) return@collect
                when (ev) {
                    is BridgeEvent.TurnCompleted -> postAlert(
                        convId = ev.convId,
                        title = ev.title.ifBlank { "Turn Completed" },
                        body = "Agent finished responding.",
                    )
                    is BridgeEvent.PermissionRequest -> postAlert(
                        convId = ev.convId,
                        title = ev.title.ifBlank { "Approval Needed" },
                        body = "Agent is waiting for your input.",
                    )
                    else -> Unit
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        sseJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ONGOING, "Bridge Monitor", NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Agent Alerts", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun buildOngoingNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.cybr_remote_icon)
            .setContentTitle("CybrRemote")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun postAlert(convId: String, title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_CONV_ID, convId)
        }
        val pi = PendingIntent.getActivity(
            this,
            convId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.cybr_remote_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(NOTIF_ID_ALERT_BASE + (convId.hashCode() and 0x7FFF), notif)
    }

    companion object {
        private const val CHANNEL_ONGOING = "cybr_bridge_monitor"
        private const val CHANNEL_ALERTS = "cybr_agent_alerts"
        private const val NOTIF_ID_ONGOING = 4001
        private const val NOTIF_ID_ALERT_BASE = 4100

        fun syncRunningState(context: Context, enabled: Boolean) {
            val intent = Intent(context, BridgeMonitorService::class.java)
            if (enabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
