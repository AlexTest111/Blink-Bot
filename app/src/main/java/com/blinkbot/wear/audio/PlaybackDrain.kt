package com.blinkbot.wear.audio

/**
 * Decides when speaker audio has actually finished.
 *
 * The playback head is the normal signal. If an underrun freezes the head,
 * the mic gate still opens once the written audio should have ended, so a
 * stalled AudioTrack cannot leave Nova deaf.
 */
class PlaybackDrain(
    private val sampleRate: Int,
    private val graceMs: Long = 180L,
    private val stallMs: Long = 450L,
) {
    enum class State {
        PLAYING,
        FINISHED,
        STALLED,
    }

    private var writtenFrames = 0L
    private var lastHead = -1L
    private var lastAdvanceAtMs = 0L
    private var lastWriteAtMs = 0L
    private var playbackStarted = false

    fun reset() {
        writtenFrames = 0L
        lastHead = -1L
        lastAdvanceAtMs = 0L
        lastWriteAtMs = 0L
        playbackStarted = false
    }

    fun onFramesWritten(frames: Long, nowMs: Long) {
        if (frames <= 0L) return
        writtenFrames += frames
        lastWriteAtMs = nowMs
    }

    fun onPlaybackStarted(nowMs: Long, headFrames: Long) {
        playbackStarted = true
        lastHead = headFrames
        lastAdvanceAtMs = nowMs
    }

    fun state(playbackHeadFrames: Long, queueEmpty: Boolean, nowMs: Long): State {
        if (!playbackStarted || writtenFrames <= 0L || !queueEmpty) return State.PLAYING
        if (playbackHeadFrames + 1 >= writtenFrames) return State.FINISHED
        val head = playbackHeadFrames.coerceAtLeast(0L)
        if (head > lastHead) {
            lastHead = head
            lastAdvanceAtMs = nowMs
        }
        val remainingMs = (writtenFrames - head) * 1000L / sampleRate.coerceAtLeast(1)
        val sinceWrite = nowMs - lastWriteAtMs
        val stalled = nowMs - lastAdvanceAtMs >= stallMs
        if (stalled && sinceWrite >= remainingMs + graceMs) return State.STALLED
        return State.PLAYING
    }
}
