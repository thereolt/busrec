package com.busrec.app.audio

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.busrec.app.BusRecApp
import com.busrec.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RecordingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notifTickerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val engine: AudioRecorderEngine
        get() = (application as BusRecApp).recorderEngine

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundWithNotification(engine.state.value)
                acquireWakeLock()
                engine.beginRecordingInternal()
                startNotificationTicker()
            }
            ACTION_TOGGLE_PAUSE -> {
                engine.togglePause()
                updateNotification(engine.state.value)
            }
            ACTION_STOP_RECORDING -> {
                engine.stopRecording()
                tearDownService()
            }
            ACTION_STOP_SERVICE -> {
                tearDownService()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification(state: RecorderState) {
        val notification = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startNotificationTicker() {
        notifTickerJob?.cancel()
        notifTickerJob = serviceScope.launch {
            while (isActive) {
                val st = engine.state.value
                if (st.mode == RecorderMode.RECORDING || st.mode == RecorderMode.PAUSED) {
                    updateNotification(st)
                }
                delay(1000L)
            }
        }
    }

    private fun updateNotification(state: RecorderState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun buildNotification(state: RecorderState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_TOGGLE_PAUSE
        }
        val pausePi = PendingIntent.getService(
            this,
            1,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_STOP_RECORDING
        }
        val stopPi = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val paused = state.mode == RecorderMode.PAUSED
        val sourceName = state.routedDeviceName ?: state.selectedDevice?.displayName ?: "Audio Input"
        val elapsedStr = formatDurationHms(state.elapsedMs)
        val limitStr = if (state.maxDuration == MaxDurationOption.UNLIMITED) "" else " / ${state.maxDuration.label}"
        val statusPrefix = if (paused) "Paused" else "Recording"

        return NotificationCompat.Builder(this, BusRecApp.CHANNEL_RECORDING)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("$statusPrefix · $elapsedStr$limitStr")
            .setContentText("$sourceName · ${state.format.shortLabel} · ${formatGain(state.gainDb)}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPi)
            .addAction(0, if (paused) "Resume" else "Pause", pausePi)
            .addAction(0, "Stop & Save", stopPi)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BusRec::RecordingWakeLock").apply {
            setReferenceCounted(false)
            // Up to 4 hours safety timeout (released early on stop)
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun tearDownService() {
        notifTickerJob?.cancel()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        notifTickerJob?.cancel()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.busrec.app.action.START"
        const val ACTION_TOGGLE_PAUSE = "com.busrec.app.action.TOGGLE_PAUSE"
        const val ACTION_STOP_RECORDING = "com.busrec.app.action.STOP_RECORDING"
        const val ACTION_STOP_SERVICE = "com.busrec.app.action.STOP_SERVICE"
        private const val NOTIFICATION_ID = 4201
    }
}

fun formatDurationHms(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d:%02d", h, m, s)
}

fun formatDurationWithTenths(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val tenths = (safe % 1000L) / 100L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d:%02d.%d", h, m, s, tenths)
}

fun formatGain(gainDb: Float): String {
    return when {
        gainDb > 0.05f -> String.format("+%.1f dB", gainDb)
        gainDb < -0.05f -> String.format("%.1f dB", gainDb)
        else -> "0.0 dB"
    }
}

fun formatFileSize(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    return when {
        b >= 1_073_741_824L -> String.format("%.2f GB", b / 1_073_741_824.0)
        b >= 1_048_576L -> String.format("%.1f MB", b / 1_048_576.0)
        b >= 1024L -> String.format("%.0f KB", b / 1024.0)
        else -> "$b B"
    }
}
