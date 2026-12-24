package com.blinkbot.wear.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.sin

class PcmPlayer(
    private val context: Context,
    private val sampleRate: Int = 24_000,
    private val onLevel: (Float) -> Unit = {},
    private val onPlaybackStarted: () -> Unit = {},
    private val onHeadFinished: () -> Unit = {},
) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private val running = AtomicBoolean(false)
    private val playing = AtomicBoolean(false)
    private val writtenBytes = AtomicInteger(0)
    private val responseWrittenBytes = AtomicInteger(0)
    private val drain = PlaybackDrain(sampleRate)
    private var track: AudioTrack? = null
    private var worker: Thread? = null
    @Volatile private var volumeScale: Float = 1f
    @Volatile private var framesWritten: Long = 0
    @Volatile private var headBase: Long = 0
    @Volatile private var headFinishedNotified: Boolean = true
    @Volatile private var trackStarted: Boolean = false
    @Volatile private var primedBytes: Int = 0
    @Volatile private var generation: Int = 0

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferBytes = PcmBuffering.streamBufferBytes(minBuf, sampleRate)
        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
            .setBufferSizeInBytes(bufferBytes)
            .build()
        AudioRouter.preferMediaOutput(audioTrack, context)
        audioTrack.setVolume(volumeScale)
        track = audioTrack
        headBase = playbackHead(audioTrack)
        // Stay paused until real PCM is buffered. play() on an empty track
        // underruns immediately and the next write logs restartIfDisabled.
        worker = thread(name = "blink-play", isDaemon = true) {
            while (running.get()) {
                val chunk = queue.poll(20, TimeUnit.MILLISECONDS)
                if (chunk == null) {
                    maybeNotifyHeadFinished(audioTrack)
                    continue
                }
                writeChunk(audioTrack, chunk)
            }
        }
    }

    fun enqueue(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        if (!running.get()) start()
        queue.offer(pcm)
        playing.set(true)
        headFinishedNotified = false
        onPlaybackStarted()
    }

    fun flush() {
        generation++
        queue.clear()
        val audioTrack = track
        try {
            audioTrack?.pause()
        } catch (_: Exception) {
        }
        audioTrack?.flush()
        playing.set(false)
        writtenBytes.set(0)
        responseWrittenBytes.set(0)
        framesWritten = 0
        primedBytes = 0
        trackStarted = false
        drain.reset()
        headBase = audioTrack?.let { playbackHead(it) } ?: 0
        headFinishedNotified = true
        onLevel(0f)
    }

    fun resetResponsePlayedMs() {
        responseWrittenBytes.set(0)
    }

    fun playedMs(): Int {
        val bytes = responseWrittenBytes.get()
        val samples = bytes / 2
        return ((samples * 1000L) / sampleRate).toInt()
    }

    fun isPlaying(): Boolean = playing.get() || queue.isNotEmpty() || !headFinishedNotified

    fun setVolumeScale(scale: Float) {
        volumeScale = scale.coerceIn(0.05f, 1f)
        track?.setVolume(volumeScale)
    }

    fun playKeepAlivePulse() {
        val frames = (sampleRate * 0.2).toInt()
        val pcm = ByteArray(frames * 2)
        for (i in 0 until frames) {
            val sample = (sin(2.0 * Math.PI * 19000.0 * i / sampleRate) * 180.0).toInt().toShort()
            pcm[i * 2] = (sample.toInt() and 0xff).toByte()
            pcm[i * 2 + 1] = (sample.toInt() shr 8).toByte()
        }
        enqueue(pcm)
    }

    fun playChime() {
        val frames = (sampleRate * 0.35).toInt()
        val pcm = ByteArray(frames * 2)
        for (i in 0 until frames) {
            val env = 1.0 - (i.toDouble() / frames)
            val sample = (sin(2.0 * Math.PI * 880.0 * i / sampleRate) * 8000.0 * env).toInt().toShort()
            pcm[i * 2] = (sample.toInt() and 0xff).toByte()
            pcm[i * 2 + 1] = (sample.toInt() shr 8).toByte()
        }
        enqueue(pcm)
    }

    fun stop() {
        running.set(false)
        queue.clear()
        try {
            track?.pause()
        } catch (_: Exception) {
        }
        worker?.join(300)
        worker = null
        track?.run {
            try {
                stop()
            } catch (_: Exception) {
            }
            release()
        }
        track = null
    }

    private fun writeChunk(audioTrack: AudioTrack, chunk: ByteArray) {
        val gen = generation
        playing.set(true)
        headFinishedNotified = false
        onLevel(PcmMath.peakLevel(chunk))
        var offset = 0
        while (offset < chunk.size && running.get() && gen == generation) {
            var wrote = audioTrack.write(chunk, offset, chunk.size - offset)
            if (gen != generation) break
            if (wrote < 0) {
                try {
                    audioTrack.play()
                } catch (_: Exception) {
                }
                wrote = audioTrack.write(chunk, offset, chunk.size - offset)
            }
            if (wrote <= 0 || gen != generation) break
            offset += wrote
            writtenBytes.addAndGet(wrote)
            responseWrittenBytes.addAndGet(wrote)
            framesWritten += wrote / 2
            primedBytes += wrote
            drain.onFramesWritten((wrote / 2).toLong(), System.currentTimeMillis())
            maybeStartPlayback(audioTrack, gen)
        }
    }

    private fun maybeStartPlayback(audioTrack: AudioTrack, gen: Int) {
        if (trackStarted || gen != generation) return
        if (!PcmBuffering.shouldStartPlayback(primedBytes, queue.isEmpty(), sampleRate)) return
        try {
            audioTrack.play()
        } catch (_: Exception) {
            return
        }
        trackStarted = true
        drain.onPlaybackStarted(System.currentTimeMillis(), framesSinceBase(audioTrack))
    }

    private fun maybeNotifyHeadFinished(audioTrack: AudioTrack) {
        if (headFinishedNotified || !trackStarted) return
        val outcome = drain.state(
            playbackHeadFrames = framesSinceBase(audioTrack),
            queueEmpty = queue.isEmpty(),
            nowMs = System.currentTimeMillis(),
        )
        if (outcome == PlaybackDrain.State.PLAYING) return
        headFinishedNotified = true
        playing.set(false)
        trackStarted = false
        primedBytes = 0
        try {
            audioTrack.pause()
        } catch (_: Exception) {
        }
        if (outcome == PlaybackDrain.State.STALLED) {
            Log.i(TAG, "playback head stalled after underrun; releasing the mic")
        }
        onLevel(0f)
        onHeadFinished()
    }

    private fun framesSinceBase(audioTrack: AudioTrack): Long {
        val head = playbackHead(audioTrack)
        return if (head >= headBase) head - headBase else (0x1_0000_0000L - headBase) + head
    }

    private fun playbackHead(audioTrack: AudioTrack): Long =
        audioTrack.playbackHeadPosition.toLong() and 0xffffffffL

    companion object {
        private const val TAG = "BlinkBotAudio"
    }
}
