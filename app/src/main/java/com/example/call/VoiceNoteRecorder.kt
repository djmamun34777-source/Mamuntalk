package com.example.call

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import java.io.File

/**
 * Real voice note recorder (AAC/M4A via MediaRecorder) and player (MediaPlayer) for Mamun Talk chats.
 */
class VoiceNoteRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    private var mediaPlayer: MediaPlayer? = null
    private var playingMessageId: String? = null

    fun startRecording(): Boolean {
        stopRecording(discard = true)
        return try {
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(22_050)
            rec.setAudioEncodingBitRate(32_000)
            rec.setMaxDuration(45_000) // Compact voice messages under Firestore size bounds
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            stopRecording(discard = true)
            false
        }
    }

    /**
     * Stops recording and returns Pair(base64Audio, durationMs) or null if discarded/failed.
     */
    fun stopRecording(discard: Boolean = false): Pair<String, Long>? {
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(300L)
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null

        val file = outputFile
        outputFile = null
        if (discard || file == null || !file.exists()) {
            file?.delete()
            return null
        }

        return try {
            val bytes = file.readBytes()
            file.delete()
            if (bytes.isEmpty()) return null
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (b64.length > 340_000) return null
            b64 to duration
        } catch (_: Exception) {
            null
        }
    }

    fun playBase64Audio(messageId: String, base64: String, onFinished: () -> Unit) {
        if (playingMessageId == messageId && mediaPlayer?.isPlaying == true) {
            stopPlayback()
            onFinished()
            return
        }
        stopPlayback()
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val temp = File(context.cacheDir, "play_$messageId.m4a")
            temp.writeBytes(bytes)
            val player = MediaPlayer().apply {
                setDataSource(temp.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                    temp.delete()
                    onFinished()
                }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    temp.delete()
                    onFinished()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = player
            playingMessageId = messageId
        } catch (_: Exception) {
            stopPlayback()
            onFinished()
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        playingMessageId = null
    }

    fun release() {
        stopRecording(discard = true)
        stopPlayback()
    }
}
