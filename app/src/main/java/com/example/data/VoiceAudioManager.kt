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
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                    onCompleted()
                }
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
}
