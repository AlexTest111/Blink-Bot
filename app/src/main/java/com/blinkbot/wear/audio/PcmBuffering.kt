package com.blinkbot.wear.audio

/**
 * Keeps a second of PCM queued so a short GC pause cannot empty the speaker,
 * and waits until a little audio is buffered before AudioTrack.play().
 */
object PcmBuffering {
    fun streamBufferBytes(minBufferBytes: Int, sampleRate: Int): Int {
        val oneSecond = sampleRate.coerceAtLeast(1) * 2
        val deepened = if (minBufferBytes > 0) minBufferBytes * 4 else 0
        val raw = maxOf(deepened, oneSecond)
        return raw + (raw and 1)
    }

    fun shouldStartPlayback(bufferedBytes: Int, queueEmpty: Boolean, sampleRate: Int): Boolean {
        if (bufferedBytes <= 0) return false
        val primeBytes = (sampleRate.coerceAtLeast(1) / 5) * 2
        return queueEmpty || bufferedBytes >= primeBytes
    }
}
