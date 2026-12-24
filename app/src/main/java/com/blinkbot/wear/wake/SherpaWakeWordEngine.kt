package com.blinkbot.wear.wake

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import com.blinkbot.wear.audio.AudioRouter
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlin.concurrent.thread

/**
 * Offline Sherpa-ONNX keyword spotter for "Nova".
 *
 * The ONNX model is loaded once and kept in memory. Starting a voice session only
 * stops the wake-word AudioRecord loop and resets the stream.
 *
 * Call [preload], [start], [pause], and [shutdown] from the wake-word control
 * thread, never from the Android main thread.
 */
class SherpaWakeWordEngine(
    private val context: Context,
    private val sensitivity: () -> Float,
) : WakeWordEngine {
    override val name: String = "sherpa-onnx"

    private val lock = Any()
    @Volatile private var running = false
    @Volatile private var listening = false
    @Volatile private var loading = false
    @Volatile private var lastError: String? = null
    @Volatile private var loadedSensitivity = Float.NaN
    private var worker: Thread? = null
    private var recorder: AudioRecord? = null
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private var onWake: (() -> Unit)? = null

    override fun isAvailable(): Boolean {
        return try {
            context.assets.list(MODEL_DIR)?.contains("tokens.txt") == true
        } catch (_: Exception) {
            false
        }
    }

    override fun status(): String {
        return when {
            lastError != null -> "sherpa-onnx · error"
            listening -> "sherpa-onnx · listening"
            loading -> "sherpa-onnx · loading"
            spotter != null -> "sherpa-onnx · ready"
            else -> "sherpa-onnx · stopped"
        }
    }

    override fun preload() {
        assertNotMainThread("preload")
        ensureSpotter()
    }

    override fun start(onWake: () -> Unit) {
        assertNotMainThread("start")
        this.onWake = onWake
        lastError = null
        if (!ensureSpotter()) return
        if (running && listening) {
            Log.i(TAG, "wake capture already running; keeping the loaded KeywordSpotter")
            return
        }
        pauseCaptureOnly()
        resetStream()
        running = true
        worker = thread(name = "blink-wake", isDaemon = true) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            var detected = false
            try {
                detected = listenLoop()
            } catch (error: Exception) {
                lastError = error.message ?: "listen failed"
                Log.i(TAG, "wake listen loop failed: ${error.message}")
            } finally {
                listening = false
                releaseCapture()
                Log.i(TAG, "wake AudioRecord released")
            }
            if (detected) {
                Log.i(TAG, "wake trigger handed off; mic is free and KeywordSpotter stays loaded")
                this.onWake?.invoke()
            }
        }
    }

    override fun pause() {
        assertNotMainThread("pause")
        Log.i(TAG, "pausing wake capture; keeping KeywordSpotter in memory")
        pauseCaptureOnly()
        resetStream()
        Log.i(TAG, "wake capture paused")
    }

    override fun shutdown() {
        assertNotMainThread("shutdown")
        Log.i(TAG, "shutting down wake engine and releasing KeywordSpotter")
        pauseCaptureOnly()
        releaseSpotter()
        loadedSensitivity = Float.NaN
        Log.i(TAG, "wake engine shut down")
    }

    private fun ensureSpotter(): Boolean {
        if (!isAvailable()) {
            lastError = "model missing"
            Log.i(TAG, "KeywordSpotter skipped: bundled KWS model is missing")
            return false
        }
        val sens = sensitivity().coerceIn(0f, 1f)
        if (spotter != null && stream != null && loadedSensitivity == sens) {
            return true
        }
        if (spotter != null) {
            Log.i(TAG, "sensitivity changed; rebuilding KeywordSpotter on the wake thread")
            pauseCaptureOnly()
            releaseSpotter()
        }
        loading = true
        val started = System.currentTimeMillis()
        Log.i(
            TAG,
            "loading KeywordSpotter once sampleRate=$SAMPLE_RATE threads=1 sensitivity=$sens " +
                "threshold=${WakeSensitivity.keywordsThreshold(sens)} score=${WakeSensitivity.keywordsScore(sens)} " +
                "thread=${Thread.currentThread().name}",
        )
        return try {
            spotter = KeywordSpotter(
                assetManager = context.assets,
                config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80, dither = 0f),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = "$MODEL_DIR/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                            decoder = "$MODEL_DIR/decoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                            joiner = "$MODEL_DIR/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                        ),
                        tokens = "$MODEL_DIR/tokens.txt",
                        numThreads = 1,
                        provider = "cpu",
                        modelType = "zipformer2",
                    ),
                    keywordsFile = "$MODEL_DIR/keywords.txt",
                    keywordsScore = WakeSensitivity.keywordsScore(sens),
                    keywordsThreshold = WakeSensitivity.keywordsThreshold(sens),
                    numTrailingBlanks = 1,
                ),
            )
            stream = spotter?.createStream()
            loadedSensitivity = sens
            lastError = null
            Log.i(TAG, "KeywordSpotter ready in ${System.currentTimeMillis() - started} ms")
            true
        } catch (error: Exception) {
            lastError = error.message ?: "spotter init failed"
            Log.i(TAG, "failed to create keyword spotter: ${error.message}")
            releaseSpotter()
            false
        } finally {
            loading = false
        }
    }

    private fun listenLoop(): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(CHUNK_SAMPLES * 2)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            lastError = "Microphone permission is missing"
            Log.i(TAG, "AudioRecord skipped: RECORD_AUDIO is not granted")
            return false
        }
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        } catch (_: SecurityException) {
            lastError = "Microphone permission was rejected"
            Log.i(TAG, "AudioRecord failed: RECORD_AUDIO was rejected")
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            lastError = "AudioRecord init failed"
            Log.i(TAG, "AudioRecord failed to initialize at ${SAMPLE_RATE}Hz")
            return false
        }
        AudioRouter.lockRecordToWatchMic(context, record)
        synchronized(lock) { recorder = record }
        record.startRecording()
        listening = true
        Log.i(TAG, "AudioRecord started 16kHz TYPE_BUILTIN_MIC chunk=$CHUNK_SAMPLES session=${record.audioSessionId}")

        val kws = spotter ?: return false
        val active = stream ?: return false
        val pcm = ShortArray(CHUNK_SAMPLES)
        val samples = FloatArray(CHUNK_SAMPLES)
        while (running) {
            val read = record.read(pcm, 0, pcm.size)
            if (read <= 0) {
                try {
                    Thread.sleep(20)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }
            for (i in 0 until read) {
                samples[i] = pcm[i] / 32768f
            }
            active.acceptWaveform(if (read == samples.size) samples else samples.copyOf(read), SAMPLE_RATE)
            while (kws.isReady(active)) {
                kws.decode(active)
                val keyword = kws.getResult(active).keyword
                if (keyword.isNotBlank()) {
                    kws.reset(active)
                    Log.i(TAG, "detected keyword=$keyword")
                    running = false
                    return true
                }
            }
        }
        return false
    }

    private fun pauseCaptureOnly() {
        val thread: Thread?
        synchronized(lock) {
            running = false
            listening = false
            thread = worker
            worker = null
        }
        if (thread != null && thread !== Thread.currentThread()) {
            thread.join(1500)
        }
        releaseCapture()
    }

    private fun resetStream() {
        val kws = spotter ?: return
        val active = stream ?: return
        try {
            kws.reset(active)
        } catch (error: Exception) {
            Log.i(TAG, "stream reset failed: ${error.message}")
        }
    }

    private fun releaseCapture() {
        synchronized(lock) {
            recorder?.run {
                try {
                    stop()
                } catch (_: Exception) {
                }
                release()
            }
            recorder = null
        }
    }

    private fun releaseSpotter() {
        try {
            stream?.release()
        } catch (_: Exception) {
        }
        stream = null
        try {
            spotter?.release()
        } catch (_: Exception) {
        }
        spotter = null
    }

    private fun assertNotMainThread(op: String) {
        val main = Looper.getMainLooper()?.thread
        check(main == null || Thread.currentThread() !== main) {
            "Sherpa $op must not run on the main thread"
        }
    }

    companion object {
        private const val TAG = "BlinkBotWake"
        const val SAMPLE_RATE = 16_000
        const val CHUNK_SAMPLES = 1_600 // 100 ms at 16 kHz
        const val MODEL_DIR = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
    }
}
