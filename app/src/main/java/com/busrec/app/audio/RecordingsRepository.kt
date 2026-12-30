package com.busrec.app.audio

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RecordingsRepository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _recordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    val recordings: StateFlow<List<RecordingItem>> = _recordings.asStateFlow()

    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    fun refresh() {
        scope.launch {
            val items = loadRecordings()
            _recordings.value = items
        }
    }

    private fun loadRecordings(): List<RecordingItem> {
        val result = mutableListOf<RecordingItem>()
        val seenNames = mutableSetOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.SIZE,
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    MediaStore.Audio.Media.IS_PENDING
                )
                val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
                val selectionArgs = arrayOf("%${OutputTargetFactory.SUBFOLDER}%")
                val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: continue
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        val size = cursor.getLong(sizeCol)
                        if (size <= 44L) continue
                        var duration = cursor.getLong(durCol)
                        if (duration <= 0L) {
                            duration = probeDurationMs(uri)
                        }
                        val ext = name.substringAfterLast('.', "").uppercase()
                        seenNames.add(name)
                        result.add(
                            RecordingItem(
                                id = id,
                                uri = uri,
                                displayName = name,
                                dateAddedMs = cursor.getLong(dateCol) * 1000L,
                                durationMs = duration,
                                sizeBytes = size,
                                formatLabel = ext.ifEmpty { "AUDIO" },
                                isMediaStore = true
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Also check fallback app-external Music/BusRec folder
        val fallbackDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
            OutputTargetFactory.SUBFOLDER
        )
        if (fallbackDir.exists()) {
            fallbackDir.listFiles()
                ?.filter { it.isFile && it.length() > 44L && !seenNames.contains(it.name) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { file ->
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val ext = file.extension.uppercase()
                    result.add(
                        RecordingItem(
                            id = file.absolutePath.hashCode().toLong(),
                            uri = uri,
                            displayName = file.name,
                            dateAddedMs = file.lastModified(),
                            durationMs = probeDurationMs(uri),
                            sizeBytes = file.length(),
                            formatLabel = ext.ifEmpty { "AUDIO" },
                            isMediaStore = false
                        )
                    )
                }
        }

        return result.sortedByDescending { it.dateAddedMs }
    }

    private fun probeDurationMs(uri: Uri): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, uri)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    fun togglePlay(item: RecordingItem) {
        val current = _playback.value
        if (current.playingUri == item.uri && mediaPlayer != null) {
            val mp = mediaPlayer!!
            if (mp.isPlaying) {
                mp.pause()
                _playback.value = current.copy(isPlaying = false, positionMs = mp.currentPosition.toLong())
            } else {
                mp.start()
                _playback.value = current.copy(isPlaying = true)
                startProgressLoop()
            }
            return
        }

        stopPlayback()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(context, item.uri)
                prepare()
                setOnCompletionListener {
                    _playback.value = PlaybackState(
                        playingUri = item.uri,
                        isPlaying = false,
                        positionMs = 0L,
                        durationMs = duration.toLong()
                    )
                    progressJob?.cancel()
                }
                start()
            }
            mediaPlayer = mp
            _playback.value = PlaybackState(
                playingUri = item.uri,
                isPlaying = true,
                positionMs = 0L,
                durationMs = mp.duration.toLong().coerceAtLeast(item.durationMs)
            )
            startProgressLoop()
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        try {
            mp.seekTo(positionMs.toInt().coerceIn(0, mp.duration))
            _playback.value = _playback.value.copy(positionMs = mp.currentPosition.toLong())
        } catch (_: Exception) {
        }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        progressJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _playback.value = PlaybackState()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                val playing = try { mp.isPlaying } catch (_: Exception) { false }
                if (!playing) break
                val pos = try { mp.currentPosition.toLong() } catch (_: Exception) { 0L }
                val dur = try { mp.duration.toLong() } catch (_: Exception) { _playback.value.durationMs }
                _playback.value = _playback.value.copy(
                    isPlaying = true,
                    positionMs = pos,
                    durationMs = dur
                )
                delay(120L)
            }
        }
    }

    fun rename(item: RecordingItem, newBaseName: String) {
        val sanitized = newBaseName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (sanitized.isEmpty()) return
        val ext = item.displayName.substringAfterLast('.', "")
        val finalName = if (ext.isNotEmpty() && !sanitized.endsWith(".$ext", ignoreCase = true)) {
            "$sanitized.$ext"
        } else {
            sanitized
        }

        scope.launch {
            try {
                if (item.isMediaStore) {
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, finalName)
                    }
                    context.contentResolver.update(item.uri, values, null, null)
                } else {
                    val dir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
                        OutputTargetFactory.SUBFOLDER
                    )
                    val oldFile = File(dir, item.displayName)
                    val newFile = File(dir, finalName)
                    if (oldFile.exists()) oldFile.renameTo(newFile)
                }
            } catch (_: Exception) {
            }
            _recordings.value = loadRecordings()
        }
    }

    fun delete(item: RecordingItem) {
        if (_playback.value.playingUri == item.uri) {
            stopPlayback()
        }
        scope.launch {
            try {
                if (item.isMediaStore) {
                    context.contentResolver.delete(item.uri, null, null)
                } else {
                    val dir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir,
                        OutputTargetFactory.SUBFOLDER
                    )
                    File(dir, item.displayName).delete()
                }
            } catch (_: Exception) {
            }
            _recordings.value = loadRecordings()
        }
    }

    fun buildShareIntent(item: RecordingItem): Intent {
        val mime = if (item.formatLabel.equals("M4A", ignoreCase = true)) "audio/mp4" else "audio/wav"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, item.uri)
            putExtra(Intent.EXTRA_TITLE, item.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share recording")
    }
}
