package com.busrec.app.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decoupled live audio monitor player that routes the post-gain signal to a chosen
 * output device (e.g., Bluetooth headphones, wired headset, or speaker) via AudioTrack.
 *
 * Uses a tiny drop-oldest queue so Bluetooth hiccups or output disconnects can NEVER
 * block the urgent AudioRecord capture thread or cause dropouts in the recorded file.
 */
class AudioMonitorPlayer {
    private val running = AtomicBoolean(false)
    private val lock = Any()

    @Volatile
    private var volume: Float = 0.8f

    @Volatile
    private var activeSampleRate: Int = 0

    @Volatile
    private var activeDeviceId: Int? = null

    private var queue: ArrayBlockingQueue<FloatArray>? = null
    private var playThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    fun isActive(): Boolean = running.get()

    fun setVolume(vol: Float) {
        volume = vol.coerceIn(0f, 1f)
    }

    fun start(sampleRate: Int, preferredDevice: AudioDeviceInfo?, initialVolume: Float): Boolean {
        synchronized(lock) {
            stopLocked()
            volume = initialVolume.coerceIn(0f, 1f)
            val track = buildAudioTrack(sampleRate, preferredDevice) ?: return false
            val q = ArrayBlockingQueue<FloatArray>(4)
            audioTrack = track
            queue = q
            activeSampleRate = sampleRate
            activeDeviceId = preferredDevice?.id
            running.set(true)

            playThread = Thread({ runPlaybackLoop(track, q) }, "BusRec-MonitorOut").apply {
                start()
            }
            return true
        }
    }

    fun restartIfNeeded(sampleRate: Int, preferredDevice: AudioDeviceInfo?, currentVolume: Float): Boolean {
        synchronized(lock) {
            if (running.get() && activeSampleRate == sampleRate && activeDeviceId == preferredDevice?.id) {
                volume = currentVolume.coerceIn(0f, 1f)
                return true
            }
        }
        return start(sampleRate, preferredDevice, currentVolume)
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    /**
     * Non-blocking feed from the capture thread. Converts mono -> stereo if needed and
     * applies independent monitor headphone gain without mutating the source array.
     */
    fun offerSamples(samples: FloatArray, sampleCount: Int, inputChannels: Int) {
        if (!running.get() || sampleCount <= 0) return
        val q = queue ?: return
        val vol = volume

        val stereo = if (inputChannels >= 2) {
            FloatArray(sampleCount) { i -> (samples[i] * vol).coerceIn(-1f, 1f) }
        } else {
            FloatArray(sampleCount * 2).also { out ->
                var o = 0
                for (i in 0 until sampleCount) {
                    val v = (samples[i] * vol).coerceIn(-1f, 1f)
                    out[o++] = v
                    out[o++] = v
                }
            }
        }

        // Drop oldest frame if playback lags so latency never builds up
        while (!q.offer(stereo)) {
            if (q.poll() == null) break
        }
    }

    private fun stopLocked() {
        running.set(false)
        val t = playThread
        playThread = null
        val q = queue
        queue = null
        q?.clear()
        val track = audioTrack
        audioTrack = null
        activeSampleRate = 0
        activeDeviceId = null

        try { track?.pause() } catch (_: Exception) {}
        try { track?.flush() } catch (_: Exception) {}
        try { t?.join(600L) } catch (_: InterruptedException) {}
        try { track?.stop() } catch (_: Exception) {}
        try { track?.release() } catch (_: Exception) {}
    }

    private fun buildAudioTrack(sampleRate: Int, preferredDevice: AudioDeviceInfo?): AudioTrack? {
        val channelMask = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_FLOAT
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelMask, encoding)
        if (minBuf <= 0) return null

        // Target ~60 ms buffer for smooth A2DP / wired playback without underruns
        val frameBytes = 2 * 4 // stereo float
        val bufBytes = maxOf(minBuf * 2, (sampleRate / 16) * frameBytes)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(channelMask)
            .setEncoding(encoding)
            .build()

        val modes = listOf(
            AudioTrack.PERFORMANCE_MODE_LOW_LATENCY,
            AudioTrack.PERFORMANCE_MODE_NONE
        )

        for (perfMode in modes) {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(perfMode)
                    .build()

                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    if (preferredDevice != null) {
                        track.setPreferredDevice(preferredDevice)
                    }
                    track.play()
                    return track
                } else {
                    track.release()
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun runPlaybackLoop(track: AudioTrack, q: ArrayBlockingQueue<FloatArray>) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        try {
            while (running.get()) {
                val chunk = q.poll(80L, TimeUnit.MILLISECONDS) ?: continue
                if (!running.get()) break
                val written = track.write(chunk, 0, chunk.size, AudioTrack.WRITE_BLOCKING)
                if (written == AudioTrack.ERROR_DEAD_OBJECT || written == AudioTrack.ERROR_INVALID_OPERATION) {
                    break
                }
            }
        } catch (_: Exception) {
        }
    }
}
