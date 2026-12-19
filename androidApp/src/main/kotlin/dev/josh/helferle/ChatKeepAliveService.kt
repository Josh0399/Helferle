package dev.josh.helferle

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.josh.helferle.core.background.BackgroundWork

/**
 * A foreground service that exists only while an AI answer is loading (ADR 0038). It does no work itself: its
 * notification tells Android that the app is busy for the user, so the network stays on after the user leaves.
 * It is started by a tap on Send, which is what the `dataSync` type is meant for.
 */
class ChatKeepAliveService : Service() {
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Waiting for the AI", NotificationManager.IMPORTANCE_LOW),
        )
        val notification =
            Notification
                .Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Helferle")
                .setContentText("Waiting for the AI's answer")
                .setOngoing(true)
                .build()
        // In onCreate, so the 10 seconds Android allows for this are never missed, even if stop comes at once.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    // Not sticky: if Android kills the process, the answer is lost anyway and nobody should restart this.
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_NOT_STICKY

    /** Android 15 limits dataSync to 6 hours a day. Stop at once, or the app is killed. */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val CHANNEL = "ai-answer"
        const val NOTIFICATION_ID = 1
    }
}

/** Starts and stops [ChatKeepAliveService]. Overlapping uses are counted, and the service stops after the last. */
class AndroidBackgroundWork(
    context: Context,
) : BackgroundWork {
    private val context = context.applicationContext
    private var running = 0

    override fun begin() {
        synchronized(this) {
            running++
            if (running > 1) return
        }
        // Refused if Android says so (for example the daily limit is used up). The answer then still loads, but
        // may fail with "No connection" when the user leaves the app.
        try {
            ContextCompat.startForegroundService(context, Intent(context, ChatKeepAliveService::class.java))
        } catch (_: RuntimeException) {
            // ForegroundServiceStartNotAllowedException is one of these. Nothing to do, see above.
        }
    }

    override fun end() {
        synchronized(this) {
            if (running == 0) return
            running--
            if (running > 0) return
        }
        context.stopService(Intent(context, ChatKeepAliveService::class.java))
    }
}
