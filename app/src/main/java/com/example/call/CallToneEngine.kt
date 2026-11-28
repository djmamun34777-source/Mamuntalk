package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Reliable call tone & ringtone engine for MAMUN TALK.
 * - Incoming calls play the device's native default ringtone via MediaPlayer (loud & universal across OEMs),
 *   automatically falling back to synthesized MODE_STREAM PCM if the system ringtone URI is unavailable.
 * - Outgoing ringback, connected, busy, ended, and failed cues use lightweight 22.05kHz MODE_STREAM PCM.
 */
class CallToneEngine(private val context: Context) {

    enum class ToneType {
        OUTGOING_RINGBACK,
        INCOMING_RINGTONE,
        CALL_CONNECTED,
        CALL_ENDED,
        BUSY,
        CALL_FAILED
    }

    private val tag = "MamunTone"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mediaLock = Any()
    private var activeJob: Job? = null
    private var activeTrack: AudioTrack? = null
    private var activePlayer: MediaPlayer? = null
    private val sampleRate = 22_050

    fun play(tone: ToneType, vibrate: Boolean = true) {
        stop()
        activeJob = scope.launch {
            when (tone) {
                ToneType.OUTGOING_RINGBACK -> loopRingback()
                ToneType.INCOMING_RINGTONE -> loopIncomingRingtone(vibrate)
                ToneType.CALL_CONNECTED -> playStreamPcm(generateChime(listOf(523.25 to 90, 783.99 to 150), 0.45), isRing = false)
                ToneType.CALL_ENDED -> playStreamPcm(generateChime(listOf(659.25 to 100, 440.0 to 160), 0.38), isRing = false)
                ToneType.BUSY -> playBusyCadence()
                ToneType.CALL_FAILED -> playStreamPcm(generateChime(listOf(587.33 to 110, 440.0 to 110, 329.63 to 200), 0.40), isRing = false)
            }
        }
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        synchronized(mediaLock) {
            releasePlayerLocked(activePlayer)
            activePlayer = null
            releaseTrackLocked(activeTrack)
            activeTrack = null
        }
        stopVibration()
    }

    private fun releasePlayerLocked(player: MediaPlayer?) {
        if (player == null) return
        try {
            if (player.isPlaying) {
                player.stop()
            }
        } catch (_: Exception) {
        }
        try {
            player.release()
        } catch (_: Exception) {
        }
    }

    private fun releaseTrackLocked(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
        } catch (_: Exception) {
        }
        try {
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }

    private suspend fun CoroutineScope.loopRingback() {
        val toneSamples = generateDualTone(425.0, 450.0, durationMs = 950, amplitude = 0.32)
        while (isActive) {
            playStreamPcm(toneSamples, isRing = false)
            delay(2500)
        }
    }

    private suspend fun CoroutineScope.loopIncomingRingtone(vibrate: Boolean) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            val nativeStarted = startSystemRingtonePlayer()
            if (nativeStarted) {
                // Keep vibration cadence running while native MediaPlayer loops the ringtone
                while (isActive) {
                    if (vibrate && ringerMode != AudioManager.RINGER_MODE_SILENT) {
                        startIncomingVibration()
                    }
                    delay(1800)
                }
                return
            }
        } else if (vibrate) {
            while (isActive) {
                startIncomingVibration()
                delay(1800)
            }
            return
        }

        // Fallback synthesized ringtone melody using MODE_STREAM
        val melody = generateChime(
            notes = listOf(
                523.25 to 160,
                659.25 to 160,
                783.99 to 160,
                987.77 to 160,
                1046.50 to 280
            ),
            amplitude = 0.55
        )
        while (isActive) {
            if (vibrate) startIncomingVibration()
            playStreamPcm(melody, isRing = true)
            delay(1300)
        }
    }

    private fun startSystemRingtonePlayer(): Boolean {
        return try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return false
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context.applicationContext, uri)
                isLooping = true
                prepare()
            }
            synchronized(mediaLock) {
                releasePlayerLocked(activePlayer)
                activePlayer = player
            }
            player.start()
            true
        } catch (e: Exception) {
            Log.w(tag, "System ringtone MediaPlayer fallback: ${e.message}")
            false
        }
    }

    private suspend fun CoroutineScope.playBusyCadence() {
        val pulse = generateDualTone(480.0, 620.0, durationMs = 240, amplitude = 0.35)
        repeat(4) {
            if (!isActive) return
            playStreamPcm(pulse, isRing = false)
            delay(240)
        }
    }

    private fun generateDualTone(freqA: Double, freqB: Double, durationMs: Int, amplitude: Double): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val samples = ShortArray(count)
        val fadeSamples = (sampleRate * 15) / 1000
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val wave = 0.5 * sin(2.0 * PI * freqA * t) + 0.5 * sin(2.0 * PI * freqB * t)
            samples[i] = (wave * amplitude * env * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return samples
    }

    private fun generateChime(notes: List<Pair<Double, Int>>, amplitude: Double): ShortArray {
        val totalSamples = notes.sumOf { (sampleRate * it.second) / 1000 }
        val buffer = ShortArray(totalSamples)
        var offset = 0
        for ((freq, durationMs) in notes) {
            val count = (sampleRate * durationMs) / 1000
            val attack = (sampleRate * 12) / 1000
            for (i in 0 until count) {
                val t = i.toDouble() / sampleRate
                val attackEnv = if (i < attack) i.toDouble() / attack else 1.0
                val decayEnv = (1.0 - (i.toDouble() / count) * 0.65).coerceAtLeast(0.05)
                val wave = 0.78 * sin(2.0 * PI * freq * t) + 0.22 * sin(2.0 * PI * freq * 2.0 * t)
                val v = (wave * amplitude * attackEnv * decayEnv * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                if (offset + i < buffer.size) {
                    buffer[offset + i] = v.toShort()
                }
            }
            offset += count
        }
        return buffer
    }

    private suspend fun playStreamPcm(pcm: ShortArray, isRing: Boolean) {
        if (pcm.isEmpty()) return
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val bufferSize = maxOf(minBuf, minOf(pcm.size * 2, 16_384))

            val usage = if (isRing) AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            else AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
            val contentType = if (isRing) AudioAttributes.CONTENT_TYPE_SONIFICATION
            else AudioAttributes.CONTENT_TYPE_SONIFICATION

            val built = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(contentType)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (built.state != AudioTrack.STATE_INITIALIZED) {
                built.release()
                return
            }

            track = built
            synchronized(mediaLock) {
                releaseTrackLocked(activeTrack)
                activeTrack = built
            }
            built.play()
            var written = 0
            while (written < pcm.size) {
                val chunk = minOf(2048, pcm.size - written)
                val res = built.write(pcm, written, chunk)
                if (res <= 0) break
                written += res
            }
            delay(80L)
        } catch (e: Exception) {
            Log.w(tag, "AudioTrack playback warning: ${e.message}")
        } finally {
            synchronized(mediaLock) {
                if (activeTrack == track) {
                    releaseTrackLocked(track)
                    activeTrack = null
                }
            }
        }
    }

    private fun startIncomingVibration() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 450, 250, 450), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 450, 250, 450), -1)
            }
        } catch (_: Exception) {
        }
    }

    private fun stopVibration() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.cancel()
        } catch (_: Exception) {
        }
    }
}
