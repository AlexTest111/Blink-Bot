package com.blinkbot.wear

import com.blinkbot.wear.audio.PcmBuffering
import com.blinkbot.wear.audio.PlaybackDrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlaybackTest {
    @Test
    fun streamBufferHoldsAtLeastOneSecondAndPlaybackWaitsForAudio() {
        val sampleRate = 24_000
        val bytes = PcmBuffering.streamBufferBytes(minBufferBytes = 4_096, sampleRate = sampleRate)
        assertTrue(bytes >= sampleRate * 2)
        assertEquals(0, bytes % 2)
        assertFalse(PcmBuffering.shouldStartPlayback(0, queueEmpty = true, sampleRate = sampleRate))
        assertFalse(PcmBuffering.shouldStartPlayback(sampleRate / 10, queueEmpty = false, sampleRate = sampleRate))
        assertTrue(PcmBuffering.shouldStartPlayback(sampleRate / 5 * 2, queueEmpty = false, sampleRate = sampleRate))
        assertTrue(PcmBuffering.shouldStartPlayback(400, queueEmpty = true, sampleRate = sampleRate))
    }

    @Test
    fun playbackHeadCatchUpFinishesAndAFrozenHeadCannotHoldTheMic() {
        val drain = PlaybackDrain(sampleRate = 24_000, graceMs = 180L, stallMs = 450L)
        assertEquals(PlaybackDrain.State.PLAYING, drain.state(0, queueEmpty = true, nowMs = 0))
        drain.onFramesWritten(24_000, nowMs = 0)
        assertEquals(PlaybackDrain.State.PLAYING, drain.state(24_000, queueEmpty = true, nowMs = 100))
        drain.onPlaybackStarted(nowMs = 0, headFrames = 0)
        assertEquals(PlaybackDrain.State.PLAYING, drain.state(12_000, queueEmpty = true, nowMs = 500))
        assertEquals(PlaybackDrain.State.FINISHED, drain.state(24_000, queueEmpty = true, nowMs = 1_000))

        val stalled = PlaybackDrain(sampleRate = 24_000, graceMs = 180L, stallMs = 450L)
        stalled.onFramesWritten(4_800, nowMs = 0)
        stalled.onPlaybackStarted(nowMs = 0, headFrames = 0)
        assertEquals(PlaybackDrain.State.PLAYING, stalled.state(0, queueEmpty = false, nowMs = 2_000))
        assertEquals(PlaybackDrain.State.PLAYING, stalled.state(0, queueEmpty = true, nowMs = 400))
        assertEquals(PlaybackDrain.State.STALLED, stalled.state(0, queueEmpty = true, nowMs = 700))
    }
}
