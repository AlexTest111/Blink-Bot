package com.blinkbot.wear.audio

import kotlin.math.max
import kotlin.math.min

/**
 * Stops the watch mic from feeding Nova's own speaker playback back into
 * OpenAI server VAD.
 *
 * Uplink stays closed while assistant audio is being generated or played,
 * and for [cooldownMs] after the AudioTrack playback head finishes.
 * A tap interrupt reopens the mic immediately. Each reopen is preceded by
 * a one-shot input-buffer clear so speaker tail audio cannot become a turn.
 *
 * Voice barge-in uses an adaptive threshold above measured speaker bleed and
 * a short syllable-dip hangover so normal wrist-distance speech can interrupt.
 */
class MicUplinkGate(
    val cooldownMs: Long = 500L,
    @Volatile var voiceInterruptEnabled: Boolean = true,
) {
    data class Step(
        val forwardMic: Boolean,
        val clearInputBuffer: Boolean,
        val playbackCycleFinished: Boolean,
    )

    data class BargeSample(
        val micRms: Float,
        val threshold: Float,
        val bleed: Float,
        val triggered: Boolean,
    )

    private var cycleOpen = false
    private var assistantAudioOpen = false
    private var hardwarePlaying = false
    private var cooldownEndsAtMs: Long? = null
    private var clearPending = false
    private var cycleFinishedPending = false
    private var startClearSent = false
    private var bargeBurstStartMs: Long? = null
    private var lastAboveThresholdMs: Long? = null
    private var bargeLatched = false
    private var bleedEma = 0f
    private var bleedReady = false
    private var bleedLearnUntilMs: Long? = null
    private val replayBytes = Array(REPLAY_SLOTS) { ByteArray(MAX_FRAME_BYTES) }
    private val replayLengths = IntArray(REPLAY_SLOTS)
    private var replayStart = 0
    private var replayCount = 0
    private var replayStoredBytes = 0
    @Volatile var lastBargeSample: BargeSample = BargeSample(0f, WATCH_BARGE_FLOOR, 0f, false)
        private set

    @Synchronized
    fun reset() {
        cycleOpen = false
        assistantAudioOpen = false
        hardwarePlaying = false
        cooldownEndsAtMs = null
        clearPending = false
        cycleFinishedPending = false
        startClearSent = false
        resetBargeTracking()
        bleedEma = 0f
        bleedReady = false
        bleedLearnUntilMs = null
        clearReplayBuffer()
    }

    /** Model started or continued emitting speaker audio. */
    @Synchronized
    fun onAssistantAudioStarted() {
        val startingCycle = !cycleOpen
        cycleOpen = true
        assistantAudioOpen = true
        hardwarePlaying = true
        cooldownEndsAtMs = null
        cycleFinishedPending = false
        if (startingCycle) {
            resetBargeTracking()
            bleedEma = 0f
            bleedReady = false
            bleedLearnUntilMs = null
        }
        if (!startClearSent) {
            clearPending = true
            startClearSent = true
        }
    }

    /** Local playback started, including a timer chime. */
    @Synchronized
    fun onHardwarePlaybackStarted() {
        cycleOpen = true
        hardwarePlaying = true
        cooldownEndsAtMs = null
        cycleFinishedPending = false
    }

    /** Server finished emitting this response's audio. */
    @Synchronized
    fun onAssistantAudioComplete(nowMs: Long) {
        assistantAudioOpen = false
        maybeStartCooldown(nowMs)
    }

    /** AudioTrack playback head has caught up with every written frame. */
    @Synchronized
    fun onPlaybackHeadFinished(nowMs: Long) {
        hardwarePlaying = false
        maybeStartCooldown(nowMs)
    }

    /**
     * Tap-to-interrupt. The caller stops playback and then [poll]s once so the
     * input buffer is cleared before the mic is forwarded again.
     */
    @Synchronized
    fun onTapInterrupt() {
        cycleOpen = false
        assistantAudioOpen = false
        hardwarePlaying = false
        cooldownEndsAtMs = null
        clearPending = true
        cycleFinishedPending = false
        startClearSent = false
        resetBargeTracking()
        bleedLearnUntilMs = null
        clearReplayBuffer()
    }

    /**
     * Keep the latest gated mic frames so a voice interrupt can replay the
     * opening words that arrived before barge-in was confirmed.
     */
    @Synchronized
    fun rememberGatedMic(pcm: ByteArray, length: Int = pcm.size) {
        if (!voiceInterruptEnabled || pcm.isEmpty() || length <= 0) return
        val count = length.coerceAtMost(pcm.size).coerceAtMost(MAX_FRAME_BYTES)
        if (replayCount == REPLAY_SLOTS) {
            replayStoredBytes -= replayLengths[replayStart]
            replayStart = (replayStart + 1) % REPLAY_SLOTS
            replayCount--
        }
        val index = (replayStart + replayCount) % REPLAY_SLOTS
        System.arraycopy(pcm, 0, replayBytes[index], 0, count)
        replayLengths[index] = count
        replayStoredBytes += count
        replayCount++
        while (replayStoredBytes > REPLAY_BYTES && replayCount > 0) {
            replayStoredBytes -= replayLengths[replayStart]
            replayStart = (replayStart + 1) % REPLAY_SLOTS
            replayCount--
        }
    }

    /** Snapshot and clear the pre-barge PCM kept for voice-interrupt replay. */
    @Synchronized
    fun takeReplayFrames(): List<ByteArray> {
        val frames = ArrayList<ByteArray>(replayCount)
        for (offset in 0 until replayCount) {
            val index = (replayStart + offset) % REPLAY_SLOTS
            frames.add(replayBytes[index].copyOf(replayLengths[index]))
        }
        clearReplayBuffer()
        return frames
    }

    @Synchronized
    fun replayBufferedBytes(): Int = replayStoredBytes

    /**
     * Local barge-in check while Nova is speaking. Returns true once when mic
     * energy stays above the adaptive threshold for about [BARGE_IN_MS],
     * allowing brief syllable dips. The uplink stays muted until the caller
     * interrupts and reopens it.
     */
    @Synchronized
    fun observeBargeIn(rms: Float, nowMs: Long, bluetoothSpeaker: Boolean): Boolean {
        if (!voiceInterruptEnabled) {
            resetBargeTracking()
            lastBargeSample = BargeSample(rms, 0f, bleedEma, false)
            return false
        }
        if (bargeLatched) {
            lastBargeSample = BargeSample(rms, bargeThreshold(bluetoothSpeaker), bleedEma, false)
            return false
        }
        advanceCooldown(nowMs)
        val gated = assistantAudioOpen || hardwarePlaying || cooldownEndsAtMs != null
        if (!gated) {
            resetBargeTracking()
            clearReplayBuffer()
            lastBargeSample = BargeSample(rms, 0f, bleedEma, false)
            return false
        }

        if (bleedLearnUntilMs == null) {
            bleedLearnUntilMs = nowMs + BLEED_LEARN_MS
        }
        if (nowMs < bleedLearnUntilMs!!) {
            bleedEma = if (!bleedReady) rms else bleedEma * 0.75f + rms * 0.25f
            bleedReady = true
            lastBargeSample = BargeSample(rms, bargeThreshold(bluetoothSpeaker), bleedEma, false)
            return false
        }

        val threshold = bargeThreshold(bluetoothSpeaker)
        // Keep tracking leftover speaker bleed between speech bursts.
        if (bargeBurstStartMs == null && rms < threshold) {
            bleedEma = bleedEma * 0.90f + rms * 0.10f
            bleedReady = true
        }

        val liveThreshold = bargeThreshold(bluetoothSpeaker)
        if (rms >= liveThreshold) {
            if (bargeBurstStartMs == null) bargeBurstStartMs = nowMs
            lastAboveThresholdMs = nowMs
        } else if (bargeBurstStartMs != null) {
            val lastAbove = lastAboveThresholdMs ?: nowMs
            if (nowMs - lastAbove > DIP_HANGOVER_MS) {
                bargeBurstStartMs = null
                lastAboveThresholdMs = null
            }
        }

        val started = bargeBurstStartMs
        val triggered = started != null && nowMs - started >= BARGE_IN_MS
        if (triggered) {
            bargeLatched = true
            bargeBurstStartMs = null
            lastAboveThresholdMs = null
        }
        lastBargeSample = BargeSample(rms, liveThreshold, bleedEma, triggered)
        return triggered
    }

    @Synchronized
    fun isGated(nowMs: Long): Boolean {
        advanceCooldown(nowMs)
        return assistantAudioOpen || hardwarePlaying || cooldownEndsAtMs != null
    }

    @Synchronized
    fun poll(nowMs: Long): Step {
        advanceCooldown(nowMs)
        val gated = assistantAudioOpen || hardwarePlaying || cooldownEndsAtMs != null
        val clear = clearPending
        clearPending = false
        val finished = cycleFinishedPending && !gated
        if (finished) {
            cycleFinishedPending = false
            cycleOpen = false
            startClearSent = false
        }
        return Step(
            forwardMic = !gated,
            clearInputBuffer = clear,
            playbackCycleFinished = finished,
        )
    }

    private fun bargeThreshold(bluetoothSpeaker: Boolean): Float {
        val bleed = if (bleedReady) bleedEma else 0f
        return if (bluetoothSpeaker) {
            min(A2DP_BARGE_CAP, max(A2DP_BARGE_RMS, bleed * 1.45f))
        } else {
            min(WATCH_BARGE_CAP, max(WATCH_BARGE_FLOOR, bleed * WATCH_BLEED_GAIN))
        }
    }

    private fun resetBargeTracking() {
        bargeBurstStartMs = null
        lastAboveThresholdMs = null
        bargeLatched = false
    }

    private fun maybeStartCooldown(nowMs: Long) {
        if (!cycleOpen) return
        if (assistantAudioOpen || hardwarePlaying) return
        if (cooldownEndsAtMs != null) return
        cooldownEndsAtMs = nowMs + cooldownMs
        clearPending = true
        cycleFinishedPending = true
    }

    companion object {
        const val BARGE_IN_MS = 320L
        const val DIP_HANGOVER_MS = 70L
        const val BLEED_LEARN_MS = 250L
        const val WATCH_BARGE_FLOOR = 0.12f
        const val WATCH_BARGE_CAP = 0.22f
        const val WATCH_BLEED_GAIN = 1.75f
        const val A2DP_BARGE_RMS = 0.045f
        const val A2DP_BARGE_CAP = 0.08f
        const val REPLAY_MS = 280
        const val REPLAY_BYTES = 24_000 * 2 * REPLAY_MS / 1000
        private const val MAX_FRAME_BYTES = 8192
        private const val REPLAY_SLOTS = 16
    }

    private fun clearReplayBuffer() {
        replayStart = 0
        replayCount = 0
        replayStoredBytes = 0
    }

    private fun advanceCooldown(nowMs: Long) {
        val ends = cooldownEndsAtMs ?: return
        if (nowMs >= ends) {
            cooldownEndsAtMs = null
        }
    }
}
