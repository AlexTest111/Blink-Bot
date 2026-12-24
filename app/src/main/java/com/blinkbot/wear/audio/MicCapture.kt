package com.blinkbot.wear.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread

class MicCapture(
    private val context: Context,
    private val sampleRate: Int,
    private val audioSource: Int = MediaRecorder.AudioSource.VOICE_RECOGNITION,
    private val onPcm: (ByteArray, Int) -> Unit,
) {
    @Volatile private var running = false
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    fun start() {
        if (running) return
        val record = openRecorder(audioSource) ?: openRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        if (record == null) return
        AudioRouter.lockRecordToWatchMic(context, record)
        attachVoiceEffects(record.audioSessionId)
        recorder = record
        running = true
        record.startRecording()
        worker = thread(name = "blink-mic", isDaemon = true) {
            val buf = ByteArray(sampleRate / 25 * 2) // ~40 ms
            try {
                while (running) {
                    val read = record.read(buf, 0, buf.size)
                    if (read > 0) {
                        // The callback must finish before the next read. Reusing
                        // this buffer avoids a copy on every mic frame.
                        onPcm(buf, read)
                    }
                }
            } finally {
                releaseRecorder(record)
            }
        }
    }

    private fun openRecorder(source: Int): AudioRecord? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(sampleRate / 5)
        val record = try {
            AudioRecord(
                source,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        } catch (_: SecurityException) {
            return null
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        return record
    }

    fun stop() {
        running = false
        val thread = worker
        worker = null
        // Joining is only safe off the UI thread. The capture thread releases the recorder itself.
        if (thread != null && thread !== Thread.currentThread() && Looper.myLooper() != Looper.getMainLooper()) {
            thread.join(500)
        }
        recorder?.let { releaseRecorder(it) }
        releaseVoiceEffects()
    }

    private fun releaseRecorder(record: AudioRecord) {
        synchronized(this) {
            if (recorder !== record && recorder != null) return
            try {
                record.stop()
            } catch (_: Exception) {
            }
            try {
                record.release()
            } catch (_: Exception) {
            }
            if (recorder === record) recorder = null
        }
    }

    private fun attachVoiceEffects(sessionId: Int) {
        releaseVoiceEffects()
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(sessionId)?.also { it.enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(sessionId)?.also { it.enabled = true }
            }.getOrNull()
        }
    }

    private fun releaseVoiceEffects() {
        runCatching { echoCanceler?.release() }
        runCatching { noiseSuppressor?.release() }
        echoCanceler = null
        noiseSuppressor = null
    }
}
