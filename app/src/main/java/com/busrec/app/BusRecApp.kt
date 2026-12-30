package com.busrec.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.busrec.app.audio.AudioRecorderEngine
import com.busrec.app.audio.OutputTargetFactory
import com.busrec.app.audio.RecordingsRepository

class BusRecApp : Application() {
    lateinit var recordingsRepository: RecordingsRepository
        private set
    lateinit var recorderEngine: AudioRecorderEngine
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        OutputTargetFactory.recoverCrashedWavIfAny(this)
        recordingsRepository = RecordingsRepository(this)
        recorderEngine = AudioRecorderEngine(this, recordingsRepository)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_RECORDING,
                "Active Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live duration and controls while BusRec is recording"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_RECORDING = "busrec_recording"
    }
}
