package com.example.data

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

data class RecordedVoiceClip(
    val filePath: String,
    val durationSec: Int,
)

class VoiceAudioManager(context: Context) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var currentPath: String? = null
    private var startMillis: Long = 0L
    var playingPath: String? = null
        private set

    fun startRecording(): Boolean {
        stopRecording()
        return try {
            val dir = File(appContext.filesDir, "voice_notes").apply { mkdirs() }
            val file = File(dir, "wasl_${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(22050)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            currentPath = file.absolutePath
            startMillis = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.e("VoiceAudio", "Failed to start recording", e)
            cleanupRecorder()
            false
        }
    }

    fun stopRecording(): RecordedVoiceClip? {
        val path = currentPath ?: return null
        val durationSec = ((System.currentTimeMillis() - startMillis) / 1000L).toInt().coerceIn(1, 600)
        return try {
            recorder?.stop()
            cleanupRecorder()
            RecordedVoiceClip(filePath = path, durationSec = durationSec)
        } catch (e: Exception) {
            Log.w("VoiceAudio", "Recording stopped early: ${e.message}")
            cleanupRecorder()
            File(path).delete()
            null
        }
    }

    fun cancelRecording() {
        val path = currentPath
        cleanupRecorder()
        if (path != null) {
            File(path).delete()
        }
    }

    fun togglePlayback(path: String, onCompleted: () -> Unit): Boolean {
        if (playingPath == path && player != null) {
            stopPlayback()
            return false
        }
        stopPlayback()
        val file = File(path)
        if (!file.exists()) {
            return false
        }
        return try {
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    onCompleted()
                    true
                }
                setOnCompletionListener {
                    stopPlayback()
                    onCompleted()
                }
                prepare()
                start()
            }
            playingPath = path
            true
        } catch (e: Exception) {
            Log.e("VoiceAudio", "Playback failed", e)
            stopPlayback()
            false
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        playingPath = null
    }

    private fun cleanupRecorder() {
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        currentPath = null
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }

    companion object {
        const val MAX_VOICE_BYTES = 3_500_000L
        const val CHUNK_RAW_BYTES = 500_000
        private const val CACHE_DIR_NAME = "wasl_audio"

        fun getCacheDir(context: Context): File {
            val dir = File(context.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

        fun saveToCache(context: Context, messageId: String, bytes: ByteArray): File {
            val safeId = messageId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val file = File(getCacheDir(context), "$safeId.m4a")
            file.writeBytes(bytes)
            return file
        }

        fun getCachedFile(context: Context, message: ChatMessage): File? {
            if (message.localAudioPath.isNotBlank()) {
                val local = File(message.localAudioPath)
                if (local.exists() && local.length() > 0L) return local
            }
            val safeId = message.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            if (safeId.isNotBlank()) {
                val cached = File(getCacheDir(context), "$safeId.m4a")
                if (cached.exists() && cached.length() > 0L) return cached
            }
            return null
        }
    }
}
