package com.blinkbot.wear.realtime

/**
 * Silence countdown starts only after Nova finishes speaking and local playback drains.
 * Long bedtime stories therefore never trip the timeout mid-story.
 */
class SilenceTimeout(
    private val timeoutMs: Long = 12_000L,
) {
    private var playbackActive: Boolean = false
    private var drainedAtMs: Long? = null
    private var armed: Boolean = false

    fun onSessionStarted() {
        playbackActive = false
        drainedAtMs = null
        armed = false
    }

    fun onAssistantPlaybackStarted() {
        playbackActive = true
        drainedAtMs = null
        armed = false
    }

    fun onAssistantPlaybackDrained(nowMs: Long) {
        playbackActive = false
        drainedAtMs = nowMs
        armed = true
    }

    fun onUserSpeech() {
        drainedAtMs = null
        armed = false
    }

    fun onThinking() {
        drainedAtMs = null
        armed = false
    }

    fun isPlaybackActive(): Boolean = playbackActive

    fun shouldDisconnect(nowMs: Long): Boolean {
        if (!armed || playbackActive) return false
        val drained = drainedAtMs ?: return false
        return nowMs - drained >= timeoutMs
    }
}
