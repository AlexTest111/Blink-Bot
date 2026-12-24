package com.blinkbot.wear

import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.RingFade
import com.blinkbot.wear.face.RingMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RingMotionTest {
    @Test
    fun ringIsHiddenUnlessNovaIsListening() {
        listOf(FaceState.IDLE, FaceState.THINKING, FaceState.TALKING).forEach { state ->
            val frame = RingMotion.frame(state, time = 3.5f, level = 1f)
            assertFalse(frame.visible)
            assertEquals(0f, frame.sweepDegrees, 0.01f)
            assertEquals(0f, frame.rotationDeg, 0.01f)
        }
    }

    @Test
    fun listeningSweepIsOneSteadyRotationThatBrightensWithTheMic() {
        val quiet = RingMotion.frame(FaceState.LISTENING, 1f, 0.05f)
        val loud = RingMotion.frame(FaceState.LISTENING, 1f, 0.95f)
        val laterQuiet = RingMotion.frame(FaceState.LISTENING, 2f, 0.05f)
        val laterLoud = RingMotion.frame(FaceState.LISTENING, 2f, 0.95f)
        assertTrue(quiet.visible)
        assertTrue(loud.sweepAlpha > quiet.sweepAlpha)
        assertTrue(loud.baseAlpha > quiet.baseAlpha)
        assertTrue(loud.pulse > quiet.pulse)
        assertEquals(RingMotion.LISTENING_DEGREES_PER_SEC, laterQuiet.rotationDeg - quiet.rotationDeg, 0.01f)
        assertEquals(laterQuiet.rotationDeg, laterLoud.rotationDeg, 0.01f)
        assertEquals(quiet.sweepDegrees, loud.sweepDegrees, 0.01f)
        assertTrue(quiet.tailDegrees > 0f)
        assertTrue(quiet.sweepDegrees > 60f)
    }

    @Test
    fun listeningRingFadesAcrossAboutTwoHundredMilliseconds() {
        var fade = 0f
        repeat(6) { fade = RingFade.step(fade, listening = true, dtSeconds = 1f / 60f) }
        assertTrue(fade > 0.4f)
        assertTrue(fade < 1f)
        repeat(6) { fade = RingFade.step(fade, listening = true, dtSeconds = 1f / 60f) }
        assertEquals(1f, fade, 0.001f)
        repeat(12) { fade = RingFade.step(fade, listening = false, dtSeconds = 1f / 60f) }
        assertEquals(0f, fade, 0.001f)
        assertEquals(0.20f, RingFade.FADE_SECONDS, 0.001f)
    }
}
