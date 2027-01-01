package com.busrec.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Environment
import android.os.Process
import android.os.StatFs
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AudioRecorderEngine(
    private val context: Context,
    private val repository: RecordingsRepository
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val dsp = AudioDsp()
    private val monitorPlayer = AudioMonitorPlayer()

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    private val _meter = MutableStateFlow(MeterData())
    val meter: StateFlow<MeterData> = _meter.asStateFlow()

    private val deviceMonitor = AudioDeviceMonitor(
        context = context,
        onInputsChanged = { devices, usbJustConnected ->
            handleDevicesChanged(devices, usbJustConnected)
        },
        onOutputsChanged = { outputs, newlyConnectedHeadphone ->
            handleOutputDevicesChanged(outputs, newlyConnectedHeadphone)
        }
    )

    private val captureRunning = AtomicBoolean(false)
    private var captureThread: Thread? = null

    @Volatile
    private var activeWriter: AudioFileWriter? = null

    @Volatile
    private var writerQueue: ArrayBlockingQueue<ByteArray>? = null

    private var writerThread: Thread? = null
    private val writerRunning = AtomicBoolean(false)

    @Volatile
    private var isPaused: Boolean = false

    @Volatile
    private var isRecordingActive: Boolean = false

    @Volatile
    private var recordedFrames: Long = 0L

    @Volatile
    private var activeSampleRate: Int = 48000

    @Volatile
    private var activeChannels: Int = 2

    @Volatile
    private var recordingDeviceId: Int? = null

    private val writerLock = Any()

    init {
        dsp.snapGainTo(_state.value.gainDb)
        deviceMonitor.start()
        refreshFreeStorage()
    }

    private fun loadInitialState(): RecorderState {
        val savedGain = prefs.getFloat(KEY_GAIN_DB, 0f).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        val savedLimiter = prefs.getBoolean(KEY_LIMITER, true)
        val savedPreMarker = prefs.getBoolean(KEY_PRE_MARKER, true)
        val savedAutoUsb = prefs.getBoolean(KEY_AUTO_USB, true)
        val savedFmt = RecordingFormat.entries.firstOrNull {
            it.name == prefs.getString(KEY_FORMAT, RecordingFormat.WAV_16BIT.name)
        } ?: RecordingFormat.WAV_16BIT
        val savedMaxDur = MaxDurationOption.entries.firstOrNull {
            it.name == prefs.getString(KEY_MAX_DUR, MaxDurationOption.TWO_HOURS.name)
        } ?: MaxDurationOption.TWO_HOURS
        val savedMonitorVol = prefs.getFloat(KEY_MONITOR_VOL, 0.8f).coerceIn(0f, 1f)
        val savedKeepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)

        return RecorderState(
            gainDb = savedGain,
            softLimiterEnabled = savedLimiter,
            keepScreenOn = savedKeepScreenOn,
            showPreGainMarker = savedPreMarker,
            autoSwitchUsb = savedAutoUsb,
            monitorVolume = savedMonitorVol,
            format = savedFmt,
            maxDuration = savedMaxDur,
            freeStorageBytes = queryFreeStorageBytes()
        )
    }

    fun onPermissionUpdated(granted: Boolean) {
        _state.update { it.copy(hasMicPermission = granted, errorMessage = if (granted) null else it.errorMessage) }
        if (granted) {
            ensureMonitoringStarted()
            repository.refresh()
        }
    }

    fun onAppForegrounded() {
        refreshFreeStorage()
        if (_state.value.hasMicPermission) {
            ensureMonitoringStarted()
        }
    }

    fun onAppBackgrounded() {
        // If not actively recording/paused, release AudioRecord so mic isn't held while idle in background
        if (!isRecordingActive) {
            stopCaptureLoop()
        }
    }

    fun setGainDb(gainDb: Float) {
        val stepped = (Math.round(gainDb * 2f) / 2f).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        _state.update { it.copy(gainDb = stepped) }
        prefs.edit().putFloat(KEY_GAIN_DB, stepped).apply()
    }

    fun nudgeGainDb(deltaDb: Float) {
        setGainDb(_state.value.gainDb + deltaDb)
    }

    fun setSoftLimiter(enabled: Boolean) {
        _state.update { it.copy(softLimiterEnabled = enabled) }
        prefs.edit().putBoolean(KEY_LIMITER, enabled).apply()
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _state.update { it.copy(keepScreenOn = enabled) }
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
    }

    fun setShowPreGainMarker(enabled: Boolean) {
        _state.update { it.copy(showPreGainMarker = enabled) }
        prefs.edit().putBoolean(KEY_PRE_MARKER, enabled).apply()
    }

    fun setAutoSwitchUsb(enabled: Boolean) {
        _state.update { it.copy(autoSwitchUsb = enabled) }
        prefs.edit().putBoolean(KEY_AUTO_USB, enabled).apply()
    }

    fun setFormat(format: RecordingFormat) {
        if (isRecordingActive) return
        _state.update { it.copy(format = format) }
        prefs.edit().putString(KEY_FORMAT, format.name).apply()
    }

    fun setMaxDuration(option: MaxDurationOption) {
        _state.update { it.copy(maxDuration = option) }
        prefs.edit().putString(KEY_MAX_DUR, option.name).apply()
    }

    fun setMonitorOutputEnabled(enabled: Boolean) {
        if (!enabled) {
            monitorPlayer.stop()
            _state.update { it.copy(monitorOutputEnabled = false) }
            return
        }
        val st = _state.value
        val target = st.selectedOutputDevice
            ?: pickBestDefaultOutput(st.availableOutputDevices, st.selectedDevice)
        if (target == null) {
            _state.update { it.copy(statusNotice = "No audio output device available") }
            return
        }
        _state.update {
            it.copy(
                monitorOutputEnabled = true,
                selectedOutputDevice = target
            )
        }
        if (st.hasMicPermission) {
            ensureMonitoringStarted()
            startMonitorOutputFor(target, activeSampleRate, st.monitorVolume)
        }
    }

    fun selectOutputDevice(device: AudioOutputDevice, enableMonitoring: Boolean = true) {
        val st = _state.value
        val shouldEnable = enableMonitoring || st.monitorOutputEnabled
        _state.update {
            it.copy(
                selectedOutputDevice = device,
                monitorOutputEnabled = shouldEnable
            )
        }
        if (shouldEnable && st.hasMicPermission) {
            ensureMonitoringStarted()
            startMonitorOutputFor(device, activeSampleRate, st.monitorVolume)
        }
    }

    fun setMonitorVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        monitorPlayer.setVolume(clamped)
        _state.update { it.copy(monitorVolume = clamped) }
        prefs.edit().putFloat(KEY_MONITOR_VOL, clamped).apply()
    }

    private fun startMonitorOutputFor(device: AudioOutputDevice, sampleRate: Int, volume: Float) {
        val info = deviceMonitor.findOutputDeviceInfo(device.id)
        val ok = monitorPlayer.restartIfNeeded(sampleRate, info, volume)
        if (!ok) {
            _state.update {
                it.copy(
                    monitorOutputEnabled = false,
                    errorMessage = "Could not route monitor audio to ${device.displayName}"
                )
            }
        }
    }

    private fun pickBestDefaultOutput(
        outputs: List<AudioOutputDevice>,
        activeInput: AudioInputDevice?
    ): AudioOutputDevice? {
        // Prefer Bluetooth or wired headphones first to avoid feedback loops
        outputs.firstOrNull { it.isHeadphoneOrBluetooth }?.let { return it }
        // Avoid routing back to the same USB mixer by default
        outputs.firstOrNull { it.kind != AudioOutputKind.USB }?.let { return it }
        return outputs.firstOrNull()
    }

    fun clearClipIndicators() {
        dsp.clearClipLatch()
        _meter.update { it.copy(clipped = false, preClipped = false) }
    }

    fun dismissNotice() {
        _state.update { it.copy(statusNotice = null, errorMessage = null) }
    }

    fun selectInputDevice(device: AudioInputDevice) {
        if (isRecordingActive) {
            _state.update { it.copy(statusNotice = "Stop recording before changing input source") }
            return
        }
        val prev = _state.value.selectedDevice
        _state.update { it.copy(selectedDevice = device, statusNotice = null, errorMessage = null) }
        if (prev?.id != device.id && _state.value.hasMicPermission) {
            restartCaptureLoop()
        }
    }

    fun requestStartRecording() {
        if (!_state.value.hasMicPermission) {
            _state.update { it.copy(errorMessage = "Microphone permission is required to capture audio") }
            return
        }
        if (isRecordingActive) return

        // Stop any playback before recording
        repository.stopPlayback()

        val free = queryFreeStorageBytes()
        _state.update { it.copy(freeStorageBytes = free) }
        if (free < MIN_FREE_BYTES_TO_START) {
            _state.update { it.copy(errorMessage = "Low storage (< 100 MB free). Free up space before recording.") }
            return
        }

        // Launch foreground service so Android 14-17 permits long screen-off capture
        val intent = Intent(context, RecordingService::class.java).apply {
            action = RecordingService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    /** Called by RecordingService once foreground notification is active. */
    fun beginRecordingInternal() {
        if (isRecordingActive) return
        if (!_state.value.hasMicPermission) return

        if (!captureRunning.get()) {
            ensureMonitoringStarted()
            // Give capture thread a moment to open AudioRecord and settle activeSampleRate/Channels
            var waited = 0
            while (!captureRunning.get() && waited < 400) {
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                waited += 20
            }
        }

        synchronized(writerLock) {
            if (isRecordingActive) return
            val st = _state.value
            val rate = activeSampleRate
            val ch = activeChannels
            val deviceTag = st.selectedDevice?.displayName ?: "Mix"

            try {
                val target = OutputTargetFactory.create(
                    context = context,
                    format = st.format,
                    deviceTag = deviceTag,
                    sampleRate = rate,
                    channels = ch
                )
                val writer: AudioFileWriter = when (st.format) {
                    RecordingFormat.WAV_16BIT -> WavStreamWriter(context, target, rate, ch)
                    RecordingFormat.M4A_AAC_256 -> M4aStreamWriter(context, target, rate, ch)
                }

                // Queue holds ~8 seconds of audio buffers to absorb flash I/O stalls cleanly
                val queue = ArrayBlockingQueue<ByteArray>(256)
                activeWriter = writer
                writerQueue = queue
                writerRunning.set(true)
                recordedFrames = 0L
                isPaused = false
                recordingDeviceId = st.selectedDevice?.id

                writerThread = Thread({ runWriterLoop(writer, queue) }, "BusRec-Writer").apply {
                    priority = Thread.NORM_PRIORITY
                    start()
                }

                dsp.clearClipLatch()
                isRecordingActive = true

                _state.update {
                    it.copy(
                        mode = RecorderMode.RECORDING,
                        elapsedMs = 0L,
                        bytesWritten = 0L,
                        droppedBuffers = 0,
                        currentFileName = writer.displayName,
                        statusNotice = null,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                isRecordingActive = false
                activeWriter = null
                writerQueue = null
                _state.update {
                    it.copy(
                        mode = if (captureRunning.get()) RecorderMode.MONITORING else RecorderMode.IDLE,
                        errorMessage = "Could not start recording: ${e.message ?: "storage error"}"
                    )
                }
                stopServiceQuietly()
            }
        }
    }

    fun togglePause() {
        if (!isRecordingActive) return
        isPaused = !isPaused
        _state.update {
            it.copy(mode = if (isPaused) RecorderMode.PAUSED else RecorderMode.RECORDING)
        }
    }

    fun stopRecording(reasonNotice: String? = null) {
        if (!isRecordingActive) {
            stopServiceQuietly()
            return
        }

        val savedName: String?
        synchronized(writerLock) {
            if (!isRecordingActive) return
            isRecordingActive = false
            isPaused = false
            recordingDeviceId = null

            writerRunning.set(false)
            val wt = writerThread
            writerThread = null
            try {
                wt?.join(4_000L)
            } catch (_: InterruptedException) {
            }

            val writer = activeWriter
            activeWriter = null
            writerQueue = null

            val finalDurationMs = if (activeSampleRate > 0) {
                (recordedFrames * 1000L) / activeSampleRate
            } else {
                _state.value.elapsedMs
            }

            savedName = if (writer != null) {
                try {
                    writer.finish(finalDurationMs)
                    writer.displayName
                } catch (_: Exception) {
                    writer.displayName
                }
            } else {
                null
            }
        }

        _state.update {
            it.copy(
                mode = if (captureRunning.get()) RecorderMode.MONITORING else RecorderMode.IDLE,
                elapsedMs = 0L,
                bytesWritten = 0L,
                droppedBuffers = 0,
                currentFileName = null,
                lastSavedFileName = savedName ?: it.lastSavedFileName,
                freeStorageBytes = queryFreeStorageBytes(),
                statusNotice = reasonNotice ?: savedName?.let { name -> "Saved $name" }
            )
        }

        stopServiceQuietly()
        repository.refresh()
    }

    private fun stopServiceQuietly() {
        try {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = RecordingService.ACTION_STOP_SERVICE
            }
            context.startService(intent)
        } catch (_: Exception) {
        }
    }

    private fun handleDevicesChanged(devices: List<AudioInputDevice>, usbJustConnected: AudioInputDevice?) {
        val current = _state.value
        val currentSelected = current.selectedDevice

        // If actively recording from a USB device that just disappeared, safely finalize!
        if (isRecordingActive && recordingDeviceId != null) {
            val stillPresent = devices.any { it.id == recordingDeviceId }
            if (!stillPresent && currentSelected?.isUsb == true) {
                stopRecording(reasonNotice = "USB mixer disconnected — recording saved safely")
            }
        }

        val nextSelected: AudioInputDevice? = when {
            usbJustConnected != null && current.autoSwitchUsb && !isRecordingActive -> usbJustConnected
            currentSelected != null && devices.any { it.id == currentSelected.id } -> {
                devices.first { it.id == currentSelected.id }
            }
            else -> devices.firstOrNull { it.isUsb } ?: devices.firstOrNull()
        }

        val switchedNotice = if (usbJustConnected != null && nextSelected?.id == usbJustConnected.id && currentSelected?.id != usbJustConnected.id) {
            "USB mixer ready: ${usbJustConnected.displayName}"
        } else {
            current.statusNotice
        }

        _state.update {
            it.copy(
                availableDevices = devices,
                selectedDevice = nextSelected,
                statusNotice = switchedNotice
            )
        }

        if (!isRecordingActive && current.hasMicPermission && nextSelected?.id != currentSelected?.id) {
            restartCaptureLoop()
        }
    }

    private fun handleOutputDevicesChanged(
        outputs: List<AudioOutputDevice>,
        newlyConnectedHeadphone: AudioOutputDevice?
    ) {
        val current = _state.value
        val prevSelected = current.selectedOutputDevice
        val prevStillPresent = prevSelected != null && outputs.any { it.id == prevSelected.id }

        // Safety mute: if active monitor output disconnects (e.g. Bluetooth drops), never blast the phone speaker
        if (current.monitorOutputEnabled && prevSelected != null && !prevStillPresent) {
            monitorPlayer.stop()
            val fallback = pickBestDefaultOutput(outputs, current.selectedDevice)
            _state.update {
                it.copy(
                    availableOutputDevices = outputs,
                    selectedOutputDevice = fallback,
                    monitorOutputEnabled = false,
                    statusNotice = "${prevSelected.displayName} disconnected — monitor out muted"
                )
            }
            return
        }

        val nextSelected: AudioOutputDevice? = when {
            newlyConnectedHeadphone != null && !current.monitorOutputEnabled -> newlyConnectedHeadphone
            prevStillPresent -> outputs.first { it.id == prevSelected!!.id }
            else -> pickBestDefaultOutput(outputs, current.selectedDevice)
        }

        _state.update {
            it.copy(
                availableOutputDevices = outputs,
                selectedOutputDevice = nextSelected
            )
        }
    }

    private fun ensureMonitoringStarted() {
        if (!_state.value.hasMicPermission) return
        if (captureRunning.get()) return
        captureRunning.set(true)
        captureThread = Thread({ runCaptureLoop() }, "BusRec-AudioCapture").apply {
            start()
        }
    }

    private fun restartCaptureLoop() {
        stopCaptureLoop()
        if (_state.value.hasMicPermission) {
            ensureMonitoringStarted()
        }
    }

    private fun stopCaptureLoop() {
        captureRunning.set(false)
        monitorPlayer.stop()
        val t = captureThread
        captureThread = null
        try {
            t?.join(1_500L)
        } catch (_: InterruptedException) {
        }
        if (!isRecordingActive) {
            dsp.resetMeters()
            _meter.value = MeterData()
            _state.update { it.copy(mode = RecorderMode.IDLE) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(preferred: AudioInputDevice?): OpenedAudioRecord? {
        val deviceInfo: AudioDeviceInfo? = preferred?.let { deviceMonitor.findInputDeviceInfo(it.id) }
        val rateCandidates = buildList {
            val supported = preferred?.supportedSampleRates.orEmpty()
            if (supported.contains(48000)) add(48000)
            if (supported.contains(44100)) add(44100)
            for (r in supported.sortedDescending()) {
                if (r in 16000..96000 && !contains(r)) add(r)
            }
            if (!contains(48000)) add(48000)
            if (!contains(44100)) add(44100)
        }

        val channelCandidates = if (preferred == null || preferred.isUsb || preferred.maxChannels >= 2) {
            listOf(
                AudioFormat.CHANNEL_IN_STEREO to 2,
                AudioFormat.CHANNEL_IN_MONO to 1
            )
        } else {
            listOf(
                AudioFormat.CHANNEL_IN_MONO to 1,
                AudioFormat.CHANNEL_IN_STEREO to 2
            )
        }

        val sourceCandidates = listOf(
            MediaRecorder.AudioSource.UNPROCESSED to "Unprocessed",
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "Clean Direct",
            MediaRecorder.AudioSource.MIC to "Standard"
        )

        val encodingCandidates = listOf(
            AudioFormat.ENCODING_PCM_FLOAT to true,
            AudioFormat.ENCODING_PCM_16BIT to false
        )

        for ((source, sourceLabel) in sourceCandidates) {
            for ((encoding, isFloat) in encodingCandidates) {
                for ((channelMask, chCount) in channelCandidates) {
                    for (rate in rateCandidates) {
                        val minBuf = AudioRecord.getMinBufferSize(rate, channelMask, encoding)
                        if (minBuf <= 0) continue
                        val bytesPerSample = if (isFloat) 4 else 2
                        val frameBytes = chCount * bytesPerSample
                        // ~85 ms buffer for smooth USB isochronous reliability without hiccups
                        val targetBuf = maxOf(minBuf * 2, (rate / 12) * frameBytes)
                        val alignedBuf = ((targetBuf + frameBytes - 1) / frameBytes) * frameBytes

                        try {
                            val format = AudioFormat.Builder()
                                .setSampleRate(rate)
                                .setChannelMask(channelMask)
                                .setEncoding(encoding)
                                .build()

                            val recorder = AudioRecord.Builder()
                                .setAudioSource(source)
                                .setAudioFormat(format)
                                .setBufferSizeInBytes(alignedBuf)
                                .build()

                            if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                                if (deviceInfo != null) {
                                    recorder.setPreferredDevice(deviceInfo)
                                }
                                return OpenedAudioRecord(
                                    record = recorder,
                                    sampleRate = rate,
                                    channels = chCount,
                                    isFloat = isFloat,
                                    sourceLabel = sourceLabel
                                )
                            } else {
                                recorder.release()
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
        return null
    }

    private fun runCaptureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val preferred = _state.value.selectedDevice
        val opened = createBestAudioRecord(preferred)
        if (opened == null) {
            captureRunning.set(false)
            _state.update {
                it.copy(
                    mode = RecorderMode.IDLE,
                    errorMessage = "Unable to open audio input. Check USB mixer connection or permissions."
                )
            }
            return
        }

        val recorder = opened.record
        activeSampleRate = opened.sampleRate
        activeChannels = opened.channels
        dsp.resetMeters()
        dsp.snapGainTo(_state.value.gainDb)

        try {
            recorder.startRecording()
        } catch (e: Exception) {
            try { recorder.release() } catch (_: Exception) {}
            captureRunning.set(false)
            _state.update {
                it.copy(
                    mode = RecorderMode.IDLE,
                    errorMessage = "Failed to start audio stream: ${e.message}"
                )
            }
            return
        }

        val routedName = recorder.routedDevice?.let { info ->
            AudioDeviceMonitor.formatDeviceName(
                info.productName?.toString()?.trim().orEmpty(),
                info.type,
                AudioDeviceMonitor.isUsbAudioType(info.type)
            )
        }

        _state.update {
            it.copy(
                mode = if (isRecordingActive) {
                    if (isPaused) RecorderMode.PAUSED else RecorderMode.RECORDING
                } else {
                    RecorderMode.MONITORING
                },
                sampleRate = opened.sampleRate,
                channelCount = opened.channels,
                isFloatPipeline = opened.isFloat,
                audioSourceLabel = opened.sourceLabel,
                routedDeviceName = routedName ?: preferred?.displayName,
                errorMessage = null
            )
        }

        // Read ~30 ms chunks (~33 fps meter updates, silky smooth and low overhead)
        val framesPerChunk = (opened.sampleRate / 33).coerceIn(512, 2048)
        val samplesPerChunk = framesPerChunk * opened.channels
        val floatBuf = FloatArray(samplesPerChunk)
        val shortBuf = if (opened.isFloat) null else ShortArray(samplesPerChunk)

        var lastUiStatsMs = 0L
        var lastStorageCheckMs = System.currentTimeMillis()
        var lastRoutedCheckMs = System.currentTimeMillis()

        try {
            while (captureRunning.get()) {
                val samplesRead: Int = if (opened.isFloat) {
                    recorder.read(floatBuf, 0, samplesPerChunk, AudioRecord.READ_BLOCKING)
                } else {
                    val count = recorder.read(shortBuf!!, 0, samplesPerChunk, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        for (i in 0 until count) {
                            floatBuf[i] = shortBuf[i] / 32768.0f
                        }
                    }
                    count
                }

                if (samplesRead <= 0) {
                    if (samplesRead == AudioRecord.ERROR_DEAD_OBJECT || samplesRead == AudioRecord.ERROR_INVALID_OPERATION) {
                        break
                    }
                    continue
                }

                val st = _state.value
                val shouldWrite = isRecordingActive && !isPaused
                val pcmOut = if (shouldWrite) ByteArray(samplesRead * 2) else null

                val meterSnapshot = dsp.processBuffer(
                    samples = floatBuf,
                    sampleCount = samplesRead,
                    channels = opened.channels,
                    sampleRate = opened.sampleRate,
                    targetGainDb = st.gainDb,
                    softLimiterEnabled = st.softLimiterEnabled,
                    pcm16Out = pcmOut
                )
                _meter.value = meterSnapshot

                // Feed post-gain, post-limiter audio to live Monitor Out if enabled
                if (st.monitorOutputEnabled) {
                    if (!monitorPlayer.isActive()) {
                        val outDev = st.selectedOutputDevice
                        if (outDev != null) {
                            startMonitorOutputFor(outDev, opened.sampleRate, st.monitorVolume)
                        }
                    }
                    monitorPlayer.offerSamples(floatBuf, samplesRead, opened.channels)
                } else if (monitorPlayer.isActive()) {
                    monitorPlayer.stop()
                }

                if (shouldWrite && pcmOut != null) {
                    val framesRead = samplesRead / opened.channels
                    recordedFrames += framesRead
                    val q = writerQueue
                    if (q != null) {
                        val offered = q.offer(pcmOut)
                        if (!offered) {
                            _state.update { it.copy(droppedBuffers = it.droppedBuffers + 1) }
                        }
                    }

                    val elapsedMs = (recordedFrames * 1000L) / opened.sampleRate
                    val now = System.currentTimeMillis()
                    if (now - lastUiStatsMs >= 100L) {
                        lastUiStatsMs = now
                        val bytes = activeWriter?.bytesWritten ?: st.bytesWritten
                        _state.update {
                            it.copy(
                                elapsedMs = elapsedMs,
                                bytesWritten = bytes
                            )
                        }
                    }

                    // Check max recording duration limit (e.g., 2h 00m)
                    val maxMs = st.maxDuration.durationMs
                    if (maxMs != Long.MAX_VALUE && elapsedMs >= maxMs) {
                        val label = st.maxDuration.label
                        Thread {
                            stopRecording(reasonNotice = "Reached $label limit — recording saved")
                        }.start()
                    }

                    // Periodic disk space safeguard every 15 seconds
                    if (now - lastStorageCheckMs >= 15_000L) {
                        lastStorageCheckMs = now
                        val free = queryFreeStorageBytes()
                        _state.update { it.copy(freeStorageBytes = free) }
                        if (free < MIN_FREE_BYTES_CRITICAL) {
                            Thread {
                                stopRecording(reasonNotice = "Storage almost full — recording saved safely")
                            }.start()
                        }
                    }
                } else {
                    // Refresh routed device label occasionally while monitoring
                    val now = System.currentTimeMillis()
                    if (now - lastRoutedCheckMs >= 2_500L) {
                        lastRoutedCheckMs = now
                        val routed = recorder.routedDevice?.let { info ->
                            AudioDeviceMonitor.formatDeviceName(
                                info.productName?.toString()?.trim().orEmpty(),
                                info.type,
                                AudioDeviceMonitor.isUsbAudioType(info.type)
                            )
                        }
                        if (routed != null && routed != _state.value.routedDeviceName) {
                            _state.update { it.copy(routedDeviceName = routed) }
                        }
                    }
                }
            }
        } finally {
            monitorPlayer.stop()
            try { recorder.stop() } catch (_: Exception) {}
            try { recorder.release() } catch (_: Exception) {}
            captureRunning.set(false)
        }
    }

    private fun runWriterLoop(writer: AudioFileWriter, queue: ArrayBlockingQueue<ByteArray>) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        try {
            while (writerRunning.get() || queue.isNotEmpty()) {
                val chunk = queue.poll(150L, TimeUnit.MILLISECONDS)
                if (chunk != null) {
                    writer.writePcm16(chunk, chunk.size)
                } else {
                    writer.flushHeaderIfDue(force = false)
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = "Write error: ${e.message}") }
        }
    }

    private fun refreshFreeStorage() {
        _state.update { it.copy(freeStorageBytes = queryFreeStorageBytes()) }
    }

    private fun queryFreeStorageBytes(): Long {
        return try {
            val path = Environment.getExternalStorageDirectory()
            val stat = StatFs(path.path)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    private data class OpenedAudioRecord(
        val record: AudioRecord,
        val sampleRate: Int,
        val channels: Int,
        val isFloat: Boolean,
        val sourceLabel: String
    )

    companion object {
        const val MIN_GAIN_DB = -36f
        const val MAX_GAIN_DB = 6f
        private const val MIN_FREE_BYTES_TO_START = 100L * 1024L * 1024L
        private const val MIN_FREE_BYTES_CRITICAL = 40L * 1024L * 1024L

        private const val PREFS_NAME = "busrec_prefs"
        private const val KEY_GAIN_DB = "gain_db"
        private const val KEY_LIMITER = "soft_limiter"
        private const val KEY_PRE_MARKER = "pre_marker"
        private const val KEY_AUTO_USB = "auto_usb"
        private const val KEY_FORMAT = "format"
        private const val KEY_MAX_DUR = "max_dur"
        private const val KEY_MONITOR_VOL = "monitor_vol"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
    }
}
