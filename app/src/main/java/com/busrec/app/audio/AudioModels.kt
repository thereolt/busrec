package com.busrec.app.audio

import android.net.Uri

enum class RecordingFormat(
    val shortLabel: String,
    val title: String,
    val subtitle: String,
    val extension: String,
    val mimeType: String,
    val approxMbPerHourStereo48k: Int
) {
    WAV_16BIT(
        shortLabel = "WAV",
        title = "WAV · 16-bit PCM",
        subtitle = "Lossless studio quality · ~690 MB/hr",
        extension = "wav",
        mimeType = "audio/wav",
        approxMbPerHourStereo48k = 691
    ),
    M4A_AAC_256(
        shortLabel = "M4A",
        title = "M4A · AAC 256 kbps",
        subtitle = "Compact high quality · ~115 MB/hr",
        extension = "m4a",
        mimeType = "audio/mp4",
        approxMbPerHourStereo48k = 115
    )
}

enum class MaxDurationOption(
    val label: String,
    val durationMs: Long
) {
    ONE_HOUR("1h", 3_600_000L),
    TWO_HOURS("2h", 7_200_000L),
    THREE_HOURS("3h", 10_800_000L),
    UNLIMITED("No limit", Long.MAX_VALUE)
}

enum class RecorderMode {
    IDLE,
    MONITORING,
    RECORDING,
    PAUSED
}

enum class AudioOutputKind {
    BLUETOOTH,
    WIRED,
    USB,
    SPEAKER
}

data class AudioInputDevice(
    val id: Int,
    val displayName: String,
    val rawName: String,
    val type: Int,
    val isUsb: Boolean,
    val supportedSampleRates: List<Int>,
    val maxChannels: Int
)

data class AudioOutputDevice(
    val id: Int,
    val displayName: String,
    val rawName: String,
    val type: Int,
    val kind: AudioOutputKind
) {
    val isHeadphoneOrBluetooth: Boolean
        get() = kind == AudioOutputKind.BLUETOOTH || kind == AudioOutputKind.WIRED
}

data class MeterData(
    val rmsLeftDb: Float = -60f,
    val rmsRightDb: Float = -60f,
    val peakLeftDb: Float = -60f,
    val peakRightDb: Float = -60f,
    val holdLeftDb: Float = -60f,
    val holdRightDb: Float = -60f,
    val prePeakLeftDb: Float = -60f,
    val prePeakRightDb: Float = -60f,
    val clipped: Boolean = false,
    val preClipped: Boolean = false,
    val limiterActive: Boolean = false,
    val isStereo: Boolean = true,
    val waveform: FloatArray = FloatArray(WAVEFORM_POINTS)
) {
    companion object {
        const val MIN_DB = -60f
        const val WAVEFORM_POINTS = 96
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MeterData) return false
        return rmsLeftDb == other.rmsLeftDb &&
            rmsRightDb == other.rmsRightDb &&
            peakLeftDb == other.peakLeftDb &&
            peakRightDb == other.peakRightDb &&
            holdLeftDb == other.holdLeftDb &&
            holdRightDb == other.holdRightDb &&
            prePeakLeftDb == other.prePeakLeftDb &&
            prePeakRightDb == other.prePeakRightDb &&
            clipped == other.clipped &&
            preClipped == other.preClipped &&
            limiterActive == other.limiterActive &&
            isStereo == other.isStereo &&
            waveform.contentEquals(other.waveform)
    }

    override fun hashCode(): Int {
        var result = rmsLeftDb.hashCode()
        result = 31 * result + rmsRightDb.hashCode()
        result = 31 * result + peakLeftDb.hashCode()
        result = 31 * result + peakRightDb.hashCode()
        result = 31 * result + holdLeftDb.hashCode()
        result = 31 * result + holdRightDb.hashCode()
        result = 31 * result + clipped.hashCode()
        result = 31 * result + preClipped.hashCode()
        result = 31 * result + limiterActive.hashCode()
        result = 31 * result + waveform.contentHashCode()
        return result
    }
}

data class RecorderState(
    val mode: RecorderMode = RecorderMode.IDLE,
    val hasMicPermission: Boolean = false,
    val elapsedMs: Long = 0L,
    val bytesWritten: Long = 0L,
    val sampleRate: Int = 48000,
    val channelCount: Int = 2,
    val isFloatPipeline: Boolean = true,
    val audioSourceLabel: String = "Unprocessed",
    val selectedDevice: AudioInputDevice? = null,
    val routedDeviceName: String? = null,
    val availableDevices: List<AudioInputDevice> = emptyList(),
    val autoSwitchUsb: Boolean = true,
    val monitorOutputEnabled: Boolean = false,
    val monitorVolume: Float = 0.8f,
    val selectedOutputDevice: AudioOutputDevice? = null,
    val availableOutputDevices: List<AudioOutputDevice> = emptyList(),
    val gainDb: Float = 0f,
    val softLimiterEnabled: Boolean = true,
    val keepScreenOn: Boolean = false,
    val showPreGainMarker: Boolean = true,
    val format: RecordingFormat = RecordingFormat.WAV_16BIT,
    val maxDuration: MaxDurationOption = MaxDurationOption.TWO_HOURS,
    val currentFileName: String? = null,
    val lastSavedFileName: String? = null,
    val droppedBuffers: Int = 0,
    val freeStorageBytes: Long = 0L,
    val statusNotice: String? = null,
    val errorMessage: String? = null
)

data class RecordingItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedMs: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val formatLabel: String,
    val isMediaStore: Boolean
)

data class PlaybackState(
    val playingUri: Uri? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)
