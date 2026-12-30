package com.busrec.app.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OutputTarget(
    val uri: Uri,
    val displayName: String,
    val pfd: ParcelFileDescriptor?,
    val fallbackFile: File?,
    val isMediaStore: Boolean
)

interface AudioFileWriter {
    val displayName: String
    val bytesWritten: Long
    fun writePcm16(data: ByteArray, length: Int)
    fun flushHeaderIfDue(force: Boolean = false)
    fun finish(durationMs: Long): Uri
    fun abort()
}

object OutputTargetFactory {
    const val SUBFOLDER = "BusRec"
    private const val PREFS_RECOVERY = "busrec_recovery"
    private const val KEY_PENDING_URI = "pending_uri"
    private const val KEY_PENDING_RATE = "pending_rate"
    private const val KEY_PENDING_CH = "pending_ch"

    fun create(
        context: Context,
        format: RecordingFormat,
        deviceTag: String,
        sampleRate: Int,
        channels: Int
    ): OutputTarget {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeTag = deviceTag
            .replace(Regex("[^A-Za-z0-9_-]"), "")
            .take(18)
            .ifEmpty { "Mix" }
        val fileName = "BusRec_${stamp}_${safeTag}.${format.extension}"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
                    put(
                        MediaStore.Audio.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MUSIC}/$SUBFOLDER"
                    )
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val pfd = resolver.openFileDescriptor(uri, "rw")
                    if (pfd != null) {
                        if (format == RecordingFormat.WAV_16BIT) {
                            markPendingForRecovery(context, uri, sampleRate, channels)
                        }
                        return OutputTarget(
                            uri = uri,
                            displayName = fileName,
                            pfd = pfd,
                            fallbackFile = null,
                            isMediaStore = true
                        )
                    } else {
                        resolver.delete(uri, null, null)
                    }
                }
            } catch (_: Exception) {
                // Fall back to app-private external Music folder
            }
        }

        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
            SUBFOLDER
        ).apply { mkdirs() }
        val file = File(dir, fileName)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return OutputTarget(
            uri = uri,
            displayName = fileName,
            pfd = null,
            fallbackFile = file,
            isMediaStore = false
        )
    }

    fun markPendingForRecovery(context: Context, uri: Uri, sampleRate: Int, channels: Int) {
        context.getSharedPreferences(PREFS_RECOVERY, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_URI, uri.toString())
            .putInt(KEY_PENDING_RATE, sampleRate)
            .putInt(KEY_PENDING_CH, channels)
            .apply()
    }

    fun clearPendingRecovery(context: Context) {
        context.getSharedPreferences(PREFS_RECOVERY, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_URI)
            .apply()
    }

    /**
     * If a previous WAV recording was killed mid-session (e.g., battery died at 1h 50m),
     * patch its RIFF header from its actual size on disk and publish it out of IS_PENDING.
     */
    fun recoverCrashedWavIfAny(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val prefs = context.getSharedPreferences(PREFS_RECOVERY, Context.MODE_PRIVATE)
        val uriStr = prefs.getString(KEY_PENDING_URI, null) ?: return
        val rate = prefs.getInt(KEY_PENDING_RATE, 48000)
        val ch = prefs.getInt(KEY_PENDING_CH, 2)
        clearPendingRecovery(context)

        try {
            val uri = Uri.parse(uriStr)
            val resolver = context.contentResolver
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).channel.use { channel ->
                    val totalSize = channel.size()
                    if (totalSize > 44L) {
                        val dataSize = totalSize - 44L
                        val header = buildWavHeader(dataSize, rate, ch, 16)
                        channel.position(0L)
                        channel.write(ByteBuffer.wrap(header))
                        channel.force(true)
                    }
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
            resolver.update(uri, values, null, null)
        } catch (_: Exception) {
        }
    }

    fun buildWavHeader(dataBytes: Long, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val clampedData = dataBytes.coerceAtMost(0xFFFFFFFEL - 36L)
        val chunkSize = (36L + clampedData).toInt()
        val subchunk2Size = clampedData.toInt()
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()

        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(chunkSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format = 1
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(subchunk2Size)
        return buf.array()
    }
}

/**
 * Crash-safe 16-bit PCM WAV writer with periodic header checkpointing every 5 seconds.
 * Easily handles 2+ hour 48kHz stereo sessions (~1.38 GB, well under the 4 GB WAV limit).
 */
class WavStreamWriter(
    private val context: Context,
    private val target: OutputTarget,
    private val sampleRate: Int,
    private val channels: Int
) : AudioFileWriter {

    override val displayName: String = target.displayName

    @Volatile
    override var bytesWritten: Long = 0L
        private set

    private var dataBytes: Long = 0L
    private var lastHeaderFlushMs: Long = System.currentTimeMillis()
    private val fos: FileOutputStream? = target.pfd?.let { FileOutputStream(it.fileDescriptor) }
    private val raf: RandomAccessFile? = target.fallbackFile?.let { RandomAccessFile(it, "rw") }
    private val channel: FileChannel = fos?.channel ?: raf!!.channel

    init {
        val header = OutputTargetFactory.buildWavHeader(0L, sampleRate, channels, 16)
        channel.position(0L)
        channel.write(ByteBuffer.wrap(header))
        bytesWritten = 44L
    }

    override fun writePcm16(data: ByteArray, length: Int) {
        if (length <= 0) return
        val buf = ByteBuffer.wrap(data, 0, length)
        while (buf.hasRemaining()) {
            channel.write(buf)
        }
        dataBytes += length
        bytesWritten = 44L + dataBytes
        flushHeaderIfDue(force = false)
    }

    override fun flushHeaderIfDue(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastHeaderFlushMs < 5_000L) return
        lastHeaderFlushMs = now
        try {
            val savedPos = channel.position()
            val header = OutputTargetFactory.buildWavHeader(dataBytes, sampleRate, channels, 16)
            channel.position(0L)
            channel.write(ByteBuffer.wrap(header))
            channel.position(savedPos)
            if (force) {
                channel.force(true)
            }
        } catch (_: Exception) {
        }
    }

    override fun finish(durationMs: Long): Uri {
        try {
            flushHeaderIfDue(force = true)
        } finally {
            try { channel.close() } catch (_: Exception) {}
            try { fos?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
            try { target.pfd?.close() } catch (_: Exception) {}
        }

        OutputTargetFactory.clearPendingRecovery(context)

        if (target.isMediaStore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                    put(MediaStore.Audio.Media.SIZE, bytesWritten)
                }
                context.contentResolver.update(target.uri, values, null, null)
            } catch (_: Exception) {
            }
        }
        return target.uri
    }

    override fun abort() {
        try { channel.close() } catch (_: Exception) {}
        try { fos?.close() } catch (_: Exception) {}
        try { raf?.close() } catch (_: Exception) {}
        try { target.pfd?.close() } catch (_: Exception) {}
        OutputTargetFactory.clearPendingRecovery(context)
        if (target.isMediaStore) {
            try { context.contentResolver.delete(target.uri, null, null) } catch (_: Exception) {}
        } else {
            try { target.fallbackFile?.delete() } catch (_: Exception) {}
        }
    }
}

/**
 * Hardware-accelerated AAC-LC 256 kbps M4A writer via MediaCodec + MediaMuxer.
 * Ideal when you want 2+ hours of clean stereo audio in ~230 MB instead of 1.38 GB.
 */
class M4aStreamWriter(
    private val context: Context,
    private val target: OutputTarget,
    private val sampleRate: Int,
    private val channels: Int,
    bitrate: Int = 256_000
) : AudioFileWriter {

    override val displayName: String = target.displayName

    @Volatile
    override var bytesWritten: Long = 0L
        private set

    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private var trackIndex = -1
    private var muxerStarted = false
    private var totalPcmFrames = 0L
    private val bufferInfo = MediaCodec.BufferInfo()

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        muxer = if (target.pfd != null) {
            MediaMuxer(target.pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            MediaMuxer(target.fallbackFile!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
    }

    override fun writePcm16(data: ByteArray, length: Int) {
        if (length <= 0) return
        val bytesPerFrame = channels * 2
        var offset = 0

        while (offset < length) {
            val inputIdx = codec.dequeueInputBuffer(10_000L)
            if (inputIdx >= 0) {
                val inputBuf = codec.getInputBuffer(inputIdx) ?: break
                inputBuf.clear()
                val chunk = minOf(inputBuf.remaining(), length - offset)
                inputBuf.put(data, offset, chunk)
                val ptsUs = (totalPcmFrames * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, chunk, ptsUs, 0)
                offset += chunk
                totalPcmFrames += (chunk / bytesPerFrame)
            }
            drainEncoder(endOfStream = false)
        }
    }

    override fun flushHeaderIfDue(force: Boolean) {
        // MediaMuxer writes moov atom on stop()
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val timeoutUs = if (endOfStream) 20_000L else 0L
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIdx >= 0 -> {
                    val encodedBuf = codec.getOutputBuffer(outIdx)
                    val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (encodedBuf != null && bufferInfo.size > 0 && !isConfig && muxerStarted) {
                        encodedBuf.position(bufferInfo.offset)
                        encodedBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encodedBuf, bufferInfo)
                        bytesWritten += bufferInfo.size
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    override fun finish(durationMs: Long): Uri {
        try {
            val inputIdx = codec.dequeueInputBuffer(50_000L)
            if (inputIdx >= 0) {
                val ptsUs = (totalPcmFrames * 1_000_000L) / sampleRate
                codec.queueInputBuffer(inputIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainEncoder(endOfStream = true)
        } catch (_: Exception) {
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
            try { target.pfd?.close() } catch (_: Exception) {}
        }

        if (target.isMediaStore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                }
                context.contentResolver.update(target.uri, values, null, null)
            } catch (_: Exception) {
            }
        }
        return target.uri
    }

    override fun abort() {
        try { codec.stop() } catch (_: Exception) {}
        try { codec.release() } catch (_: Exception) {}
        try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
        try { muxer.release() } catch (_: Exception) {}
        try { target.pfd?.close() } catch (_: Exception) {}
        if (target.isMediaStore) {
            try { context.contentResolver.delete(target.uri, null, null) } catch (_: Exception) {}
        } else {
            try { target.fallbackFile?.delete() } catch (_: Exception) {}
        }
    }
}
