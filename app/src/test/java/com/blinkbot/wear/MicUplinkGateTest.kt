package com.blinkbot.wear

import com.blinkbot.wear.audio.MicUplinkGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class MicUplinkGateTest {
    @Test
    fun micIsMutedDuringPlaybackAndCooldownThenClearedBeforeReopen() {
        val gate = MicUplinkGate(cooldownMs = 500L)
        assertTrue(gate.poll(0).forwardMic)

        gate.onAssistantAudioStarted()
        val started = gate.poll(10)
        assertFalse(started.forwardMic)
        assertTrue(started.clearInputBuffer)

        // A gap where the speaker caught up but the model is still generating stays muted.
        gate.onPlaybackHeadFinished(40)
        assertFalse(gate.poll(80).forwardMic)

        gate.onAssistantAudioComplete(100)
        val ended = gate.poll(120)
        assertFalse(ended.forwardMic)
        assertTrue(ended.clearInputBuffer)

        assertFalse(gate.poll(599).forwardMic)
        val reopened = gate.poll(600)
        assertTrue(reopened.forwardMic)
        assertTrue(reopened.playbackCycleFinished)
        assertFalse(reopened.clearInputBuffer)
    }

    @Test
    fun tapInterruptClearsBufferAndListensImmediately() {
        val gate = MicUplinkGate(cooldownMs = 500L)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        assertTrue(gate.isGated(20))

        gate.onTapInterrupt()
        val step = gate.poll(25)
        assertTrue(step.clearInputBuffer)
        assertTrue(step.forwardMic)
        assertFalse(gate.isGated(25))
        assertFalse(step.playbackCycleFinished)
    }

    @Test
    fun voiceInterruptOffIgnoresLoudMicEnergyDuringPlayback() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = false)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        assertFalse(gate.observeBargeIn(0.9f, 10, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.9f, 400, bluetoothSpeaker = false))
        assertTrue(gate.isGated(400))
        assertFalse(gate.poll(400).forwardMic)
    }

    @Test
    fun watchBargeInAcceptsWristSpeechAndIgnoresShortSyllableDips() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        learnBleed(gate, bluetoothSpeaker = false, rms = 0.04f, startMs = 0)

        // Speaker bleed at wrist distance stays under the adaptive watch threshold.
        assertFalse(gate.observeBargeIn(0.04f, 270, bluetoothSpeaker = false))
        assertTrue(gate.lastBargeSample.threshold >= MicUplinkGate.WATCH_BARGE_FLOOR)
        assertTrue(gate.lastBargeSample.threshold <= 0.16f)
        assertFalse(gate.observeBargeIn(0.05f, 290, bluetoothSpeaker = false))

        // A clear voice, including a brief syllable dip, still counts as one burst.
        assertFalse(gate.observeBargeIn(0.18f, 320, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.04f, 360, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.18f, 400, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.18f, 600, bluetoothSpeaker = false))
        assertTrue(gate.observeBargeIn(0.18f, 650, bluetoothSpeaker = false))
        assertTrue(gate.lastBargeSample.triggered)
        assertFalse(gate.poll(500).forwardMic)
        assertFalse(gate.observeBargeIn(0.09f, 520, bluetoothSpeaker = false))
    }

    @Test
    fun watchBargeInResetsAfterALongQuietGap() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        learnBleed(gate, bluetoothSpeaker = false, rms = 0.03f, startMs = 0)
        assertFalse(gate.observeBargeIn(0.18f, 270, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.03f, 360, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.18f, 380, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.18f, 680, bluetoothSpeaker = false))
        assertTrue(gate.observeBargeIn(0.18f, 710, bluetoothSpeaker = false))
    }

    @Test
    fun adaptiveWatchThresholdRisesWithBleedAndStaysCapped() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        learnBleed(gate, bluetoothSpeaker = false, rms = 0.06f, startMs = 0)
        val raised = gate.lastBargeSample.threshold
        val expected = min(
            MicUplinkGate.WATCH_BARGE_CAP,
            max(MicUplinkGate.WATCH_BARGE_FLOOR, 0.06f * MicUplinkGate.WATCH_BLEED_GAIN),
        )
        assertTrue(raised >= MicUplinkGate.WATCH_BARGE_FLOOR)
        assertTrue(raised <= MicUplinkGate.WATCH_BARGE_CAP)
        assertEquals(expected, raised, 0.01f)

        // Speech that only matches the louder bleed does not interrupt.
        assertFalse(gate.observeBargeIn(0.09f, 280, bluetoothSpeaker = false))
        assertFalse(gate.observeBargeIn(0.09f, 500, bluetoothSpeaker = false))

        gate.onTapInterrupt()
        gate.onAssistantAudioStarted()
        gate.poll(520)
        learnBleed(gate, bluetoothSpeaker = false, rms = 0.16f, startMs = 540)
        assertEquals(MicUplinkGate.WATCH_BARGE_CAP, gate.lastBargeSample.threshold, 0.0001f)
    }

    @Test
    fun gatedMicKeepsAbout280MsForVoiceInterruptReplay() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        val frameBytes = 24_000 / 25 * 2
        repeat(10) { index ->
            val frame = ByteArray(frameBytes) { index.toByte() }
            gate.rememberGatedMic(frame)
        }
        assertTrue(gate.replayBufferedBytes() <= MicUplinkGate.REPLAY_BYTES)
        assertTrue(gate.replayBufferedBytes() >= MicUplinkGate.REPLAY_BYTES - frameBytes)
        val replay = gate.takeReplayFrames()
        assertEquals(7, replay.size)
        assertEquals(3.toByte(), replay.first().first())
        assertEquals(9.toByte(), replay.last().first())
        assertEquals(0, gate.replayBufferedBytes())
        assertTrue(gate.takeReplayFrames().isEmpty())

        gate.rememberGatedMic(ByteArray(frameBytes) { 1 })
        gate.onTapInterrupt()
        assertEquals(0, gate.replayBufferedBytes())
    }

    @Test
    fun bluetoothBargeInUsesLowerThresholdAndTheSameDipTolerance() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        learnBleed(gate, bluetoothSpeaker = true, rms = 0.02f, startMs = 0)
        assertFalse(gate.observeBargeIn(0.02f, 270, bluetoothSpeaker = true))
        assertTrue(gate.lastBargeSample.threshold <= 0.05f)
        assertFalse(gate.observeBargeIn(0.05f, 300, bluetoothSpeaker = true))
        assertFalse(gate.observeBargeIn(0.02f, 340, bluetoothSpeaker = true))
        assertFalse(gate.observeBargeIn(0.05f, 380, bluetoothSpeaker = true))
        assertFalse(gate.observeBargeIn(0.05f, 600, bluetoothSpeaker = true))
        assertTrue(gate.observeBargeIn(0.05f, 630, bluetoothSpeaker = true))
    }

    @Test
    fun watchSpeakerLeakAroundPointOneDoesNotCancelPlayback() {
        val gate = MicUplinkGate(cooldownMs = 500L, voiceInterruptEnabled = true)
        gate.onAssistantAudioStarted()
        gate.poll(0)
        learnBleed(gate, bluetoothSpeaker = false, rms = 0.007f, startMs = 0)
        var time = MicUplinkGate.BLEED_LEARN_MS + 20
        val end = time + 600
        while (time <= end) {
            assertFalse(gate.observeBargeIn(0.099f, time, bluetoothSpeaker = false))
            time += 20
        }
        assertTrue(gate.lastBargeSample.threshold > 0.099f)
        assertFalse(gate.observeBargeIn(0.18f, end + 20, bluetoothSpeaker = false))
        assertTrue(gate.observeBargeIn(0.18f, end + 20 + MicUplinkGate.BARGE_IN_MS, bluetoothSpeaker = false))
    }

    private fun learnBleed(
        gate: MicUplinkGate,
        bluetoothSpeaker: Boolean,
        rms: Float,
        startMs: Long,
    ) {
        var t = startMs
        while (t <= startMs + MicUplinkGate.BLEED_LEARN_MS) {
            assertFalse(gate.observeBargeIn(rms, t, bluetoothSpeaker))
            t += 25
        }
    }
}
