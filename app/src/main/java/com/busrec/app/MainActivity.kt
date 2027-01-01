package com.busrec.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.busrec.app.ui.RecorderScreen
import com.busrec.app.ui.theme.BusRecTheme

class MainActivity : ComponentActivity() {

    private val app: BusRecApp
        get() = application as BusRecApp

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO]
            ?: hasMicPermission()
        app.recorderEngine.onPermissionUpdated(micGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val micGranted = hasMicPermission()
        app.recorderEngine.onPermissionUpdated(micGranted)
        if (!micGranted) {
            requestRequiredPermissions()
        }

        setContent {
            BusRecTheme {
                val state by app.recorderEngine.state.collectAsState()
                val meter by app.recorderEngine.meter.collectAsState()
                val recordings by app.recordingsRepository.recordings.collectAsState()
                val playback by app.recordingsRepository.playback.collectAsState()

                LaunchedEffect(state.keepScreenOn) {
                    if (state.keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                RecorderScreen(
                    state = state,
                    meter = meter,
                    recordings = recordings,
                    playback = playback,
                    onRequestPermission = { requestRequiredPermissions() },
                    onSelectDevice = { app.recorderEngine.selectInputDevice(it) },
                    onAutoSwitchUsbChange = { app.recorderEngine.setAutoSwitchUsb(it) },
                    onToggleMonitorOutput = { app.recorderEngine.setMonitorOutputEnabled(it) },
                    onSelectOutputDevice = { app.recorderEngine.selectOutputDevice(it, enableMonitoring = true) },
                    onMonitorVolumeChange = { app.recorderEngine.setMonitorVolume(it) },
                    onGainChange = { app.recorderEngine.setGainDb(it) },
                    onNudgeGain = { app.recorderEngine.nudgeGainDb(it) },
                    onSoftLimiterChange = { app.recorderEngine.setSoftLimiter(it) },
                    onSelectFormat = { app.recorderEngine.setFormat(it) },
                    onSelectMaxDuration = { app.recorderEngine.setMaxDuration(it) },
                    onKeepScreenOnChange = { app.recorderEngine.setKeepScreenOn(it) },
                    onResetClip = { app.recorderEngine.clearClipIndicators() },
                    onStartRecording = { app.recorderEngine.requestStartRecording() },
                    onTogglePause = { app.recorderEngine.togglePause() },
                    onStopRecording = { app.recorderEngine.stopRecording() },
                    onDismissNotice = { app.recorderEngine.dismissNotice() },
                    onTogglePlay = {
                        if (state.monitorOutputEnabled) {
                            app.recorderEngine.setMonitorOutputEnabled(false)
                        }
                        app.recordingsRepository.togglePlay(it)
                    },
                    onSeek = { app.recordingsRepository.seekTo(it) },
                    onShare = { startActivity(app.recordingsRepository.buildShareIntent(it)) },
                    onRename = { item, newName -> app.recordingsRepository.rename(item, newName) },
                    onDelete = { app.recordingsRepository.delete(it) }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val micGranted = hasMicPermission()
        app.recorderEngine.onPermissionUpdated(micGranted)
        app.recorderEngine.onAppForegrounded()
        app.recordingsRepository.refresh()
    }

    override fun onStop() {
        super.onStop()
        app.recorderEngine.onAppBackgrounded()
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestRequiredPermissions() {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }
}
