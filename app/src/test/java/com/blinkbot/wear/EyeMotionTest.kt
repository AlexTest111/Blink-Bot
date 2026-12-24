package com.blinkbot.wear

import com.blinkbot.wear.face.EyeMotion
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.FaceUiState
import com.blinkbot.wear.face.Mood
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EyeMotionTest {
    @Test
    fun idleEyesStayAwakeWithVisiblePupilsAndCuriousGlances() {
        val motion = EyeMotion()
        val idle = FaceUiState(faceState = FaceState.IDLE, mood = Mood.NEUTRAL)
        motion.reset(idle, 0f)
        var minX = motion.left.pupilX
        var maxX = motion.left.pupilX
        var t = 0f
        repeat(360) {
            t += 1f / 60f
            motion.step(1f / 60f, t, idle)
            minX = minOf(minX, motion.left.pupilX)
            maxX = maxOf(maxX, motion.left.pupilX)
        }
        assertTrue(motion.left.showPupil)
        assertTrue(motion.right.showPupil)
        assertTrue(motion.left.open > 0.75f)
        assertTrue(motion.left.glow > 0.85f)
        assertTrue(maxX - minX > 0.18f)
        assertFalse(motion.useArcEyes)
    }

    @Test
    fun talkingEyesStayOpenAndAliveInsteadOfFrozenSmileArcs() {
        val motion = EyeMotion()
        val talking = FaceUiState(
            faceState = FaceState.TALKING,
            mood = Mood.NEUTRAL,
            outputLevel = 0.45f,
        )
        motion.reset(talking, 0f)
        var t = 0f
        var minOpen = motion.left.open
        var maxOpen = motion.left.open
        var minY = motion.left.pupilY
        var maxY = motion.left.pupilY
        repeat(90) {
            t += 1f / 60f
            motion.step(1f / 60f, t, talking)
            minOpen = minOf(minOpen, motion.left.open)
            maxOpen = maxOf(maxOpen, motion.left.open)
            minY = minOf(minY, motion.left.pupilY)
            maxY = maxOf(maxY, motion.left.pupilY)
        }
        assertTrue(motion.left.open > 0.50f)
        assertTrue(motion.left.smile < 0.80f)
        assertFalse(motion.useArcEyes)
        assertTrue(maxOpen - minOpen > 0.01f || maxY - minY > 0.02f)
        assertTrue(motion.left.showPupil)
    }

    @Test
    fun happyTalkingKeepsOpenSmilingEyes() {
        val motion = EyeMotion()
        val talking = FaceUiState(
            faceState = FaceState.TALKING,
            mood = Mood.HAPPY,
            outputLevel = 0.5f,
        )
        motion.reset(talking, 0f)
        var t = 0f
        repeat(45) {
            t += 1f / 60f
            motion.step(1f / 60f, t, talking)
        }
        val lids = com.blinkbot.wear.face.EyelidShape.fromPose(motion.left)
        assertTrue(motion.left.smile >= 0.82f)
        assertTrue(motion.left.open > 0.85f)
        assertTrue(lids.aperture > 0.68f)
        assertFalse(lids.squinting)
        assertTrue(lids.tiltDegrees == 0f)
        assertTrue(lids.lowerCover in 0.16f..0.34f)
        assertTrue(lids.smileCurve > 0.10f)
    }

    @Test
    fun neutralIdleAndTalkingDoNotSquintOutsideBlinks() {
        val motion = EyeMotion()
        val idle = FaceUiState(faceState = FaceState.IDLE, mood = Mood.NEUTRAL)
        motion.reset(idle, 0f)
        var t = 0f
        var checked = 0
        repeat(12 * 60) {
            t += 1f / 60f
            motion.step(1f / 60f, t, idle)
            if (motion.left.blink < 0.15f) {
                val lids = com.blinkbot.wear.face.EyelidShape.fromPose(motion.left)
                assertTrue("idle aperture ${lids.aperture} at $t", lids.aperture > 0.80f)
                assertFalse(lids.squinting)
                checked++
            }
        }
        assertTrue(checked > 400)

        val talkingMotion = EyeMotion()
        val talking = FaceUiState(faceState = FaceState.TALKING, mood = Mood.NEUTRAL, outputLevel = 0.95f)
        talkingMotion.reset(talking, 0f)
        t = 0f
        repeat(90) {
            t += 1f / 60f
            talkingMotion.step(1f / 60f, t, talking)
            if (talkingMotion.left.blink < 0.15f) {
                val lids = com.blinkbot.wear.face.EyelidShape.fromPose(talkingMotion.left)
                assertTrue(lids.aperture > 0.78f)
                assertFalse(lids.squinting)
            }
        }
    }

    @Test
    fun faceStateChangesEaseInsteadOfSnapping() {
        val motion = EyeMotion()
        val idle = FaceUiState(faceState = FaceState.IDLE)
        motion.reset(idle, 0f)
        val startY = motion.left.pupilY
        val thinking = idle.copy(faceState = FaceState.THINKING)
        motion.step(1f / 60f, 1f / 60f, thinking)
        val earlyY = motion.left.pupilY
        repeat(8) { frame ->
            motion.step(1f / 60f, (frame + 2) / 60f, thinking)
        }
        val laterY = motion.left.pupilY
        assertTrue(earlyY < startY)
        assertTrue(laterY < earlyY)
        assertTrue(earlyY > -0.50f)
        assertTrue(motion.left.open != motion.right.open || motion.left.brow != motion.right.brow)
    }

    @Test
    fun listeningPupilsAndGlowReactToChildSpeech() {
        val quiet = EyeMotion()
        val loud = EyeMotion()
        val quietState = FaceUiState(faceState = FaceState.LISTENING, inputLevel = 0.05f)
        val loudState = FaceUiState(faceState = FaceState.LISTENING, inputLevel = 0.95f)
        quiet.reset(quietState, 0f)
        loud.reset(loudState, 0f)
        var t = 0f
        repeat(30) {
            t += 1f / 60f
            quiet.step(1f / 60f, t, quietState)
            loud.step(1f / 60f, t, loudState)
        }
        assertTrue(loud.left.pupilScale > quiet.left.pupilScale)
        assertTrue(loud.left.glow > quiet.left.glow)
        assertTrue(loud.left.open > 0.85f)
        assertTrue(loud.left.showPupil)
    }

    @Test
    fun talkingGlowAndShapeReactToVoiceAmplitude() {
        val soft = EyeMotion()
        val loud = EyeMotion()
        val softState = FaceUiState(faceState = FaceState.TALKING, outputLevel = 0.08f)
        val loudState = FaceUiState(faceState = FaceState.TALKING, outputLevel = 0.95f)
        soft.reset(softState, 0f)
        loud.reset(loudState, 0f)
        var t = 0f
        repeat(20) {
            t += 1f / 60f
            soft.step(1f / 60f, t, softState)
            loud.step(1f / 60f, t, loudState)
        }
        assertTrue(loud.left.glow > soft.left.glow)
        assertTrue(loud.left.widthScale > soft.left.widthScale)
        assertTrue(loud.left.heightScale < soft.left.heightScale)
    }

    @Test
    fun blinksUseVariedIntervalsAndOccasionalDoubleBlinks() {
        val starts = mutableListOf<Float>()
        var previous = 0f
        var t = 0f
        while (t < 42f) {
            val amount = EyeMotion.blinkAmount(t, sleepy = false)
            if (previous < 0.45f && amount >= 0.45f) starts += t
            previous = amount
            t += 1f / 120f
        }
        assertTrue(starts.size >= 8)
        var varied = false
        var sawDouble = false
        var firstGap = -1f
        for (i in 1 until starts.size) {
            val gap = starts[i] - starts[i - 1]
            if (gap < 0.55f) {
                sawDouble = true
            } else {
                assertTrue("blink gap $gap", gap in 2.25f..5.45f)
                if (firstGap < 0f) firstGap = gap else if (abs(gap - firstGap) > 0.15f) varied = true
            }
        }
        assertTrue(varied)
        assertTrue(sawDouble)
        for (index in 0 until 12) {
            val interval = EyeMotion.blinkInterval(index, sleepy = false)
            assertTrue(interval in 2.4f..5.2f)
        }
    }

    @Test
    fun blinkSquashesHeightAndWidensEyes() {
        var t = 0f
        var peak = 0f
        var peakTime = 0f
        while (t < 8f) {
            val amount = EyeMotion.blinkAmount(t, sleepy = false)
            if (amount > peak) {
                peak = amount
                peakTime = t
            }
            t += 1f / 120f
        }
        assertTrue(peak > 0.8f)
        val motion = EyeMotion()
        val idle = FaceUiState(faceState = FaceState.IDLE)
        motion.reset(idle, peakTime)
        motion.step(1f / 60f, peakTime, idle)
        assertTrue(motion.left.heightScale < 0.45f)
        assertTrue(motion.left.widthScale > 1.02f)
        assertTrue(motion.left.open < 0.35f)
    }

    @Test
    fun sleepyMoodKeepsHeavyLidsAndDimmerGlow() {
        val motion = EyeMotion()
        val sleepy = FaceUiState(faceState = FaceState.IDLE, mood = Mood.SLEEPY)
        motion.reset(sleepy, 0f)
        var t = 0f
        repeat(40) {
            t += 1f / 60f
            motion.step(1f / 60f, t, sleepy)
        }
        assertTrue(motion.left.open < 0.50f)
        assertTrue(motion.left.upperLid > 0.45f)
        assertTrue(motion.left.glow < 0.75f)
        assertFalse(motion.left.showPupil)
    }

    @Test
    fun curiousMoodMakesTheLeftEyeLarger() {
        val motion = EyeMotion()
        val curious = FaceUiState(faceState = FaceState.IDLE, mood = Mood.CURIOUS)
        motion.reset(curious, 0f)
        var t = 0f
        repeat(24) {
            t += 1f / 60f
            motion.step(1f / 60f, t, curious)
        }
        assertTrue(motion.left.widthScale > motion.right.widthScale)
        assertTrue(motion.left.brow > motion.right.brow)
    }
}
