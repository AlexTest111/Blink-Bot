package com.blinkbot.wear

import com.blinkbot.wear.face.EyeMotion
import com.blinkbot.wear.face.EyePose
import com.blinkbot.wear.face.EyelidShape
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.FaceUiState
import com.blinkbot.wear.face.Mood
import com.blinkbot.wear.face.ReplyExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EyelidShapeTest {
    @Test
    fun happyLidsStayOpenAndSmileWithoutAWorriedTilt() {
        val motion = settled(FaceState.TALKING, Mood.HAPPY)
        val happy = EyelidShape.fromPose(motion.left)
        val curious = EyelidShape.fromPose(settled(FaceState.TALKING, Mood.CURIOUS).left)
        assertTrue(happy.aperture > 0.68f)
        assertFalse(happy.squinting)
        assertEquals(0f, happy.tiltDegrees, 0.001f)
        assertTrue(happy.smileCurve > curious.smileCurve)
        assertTrue(happy.lowerCover > curious.lowerCover)
        assertTrue(happy.upperCover < 0.08f)
        assertTrue(curious.tiltDegrees == 0f)
        assertFalse(curious.squinting)
    }

    @Test
    fun laughingAndSleepyMayNarrowButIdleDoesNot() {
        val laughing = EyelidShape.fromPose(settled(FaceState.IDLE, Mood.LAUGHING).left)
        val sleepy = EyelidShape.fromPose(settled(FaceState.IDLE, Mood.SLEEPY).left)
        val idle = EyelidShape.fromPose(settled(FaceState.IDLE, Mood.NEUTRAL).left)
        assertTrue(laughing.squinting)
        assertTrue(sleepy.upperCover > 0.45f)
        assertFalse(idle.squinting)
        assertTrue(idle.aperture > 0.85f)
    }

    @Test
    fun blinkClosesTheLidsAndThenReopens() {
        val open = EyePose().apply {
            upperLid = 0.02f
            lowerLid = 0.04f
            blink = 0f
        }
        val shut = EyePose().apply {
            upperLid = 0.72f
            lowerLid = 0.04f
            blink = 1f
        }
        assertTrue(EyelidShape.fromPose(open).aperture > 0.85f)
        assertTrue(EyelidShape.fromPose(shut).upperCover >= 0.99f)
        assertTrue(EyelidShape.fromPose(shut).lowerCover >= 0.99f)
        assertTrue(EyelidShape.fromPose(shut).squinting)
    }

    @Test
    fun positiveReplyOverridesAWorriedLookingMood() {
        assertEquals(
            Mood.HAPPY,
            ReplyExpression.resolve(Mood.CURIOUS, "I'm feeling great today!", bedtimeMode = false),
        )
        assertEquals(
            Mood.HAPPY,
            ReplyExpression.resolve(Mood.NEUTRAL, "I am happy to play.", bedtimeMode = false),
        )
        assertEquals(
            Mood.EXCITED,
            ReplyExpression.resolve(Mood.EXCITED, "Feeling great!", bedtimeMode = false),
        )
        assertEquals(
            Mood.CURIOUS,
            ReplyExpression.resolve(Mood.CURIOUS, "What should we play?", bedtimeMode = false),
        )
        assertEquals(
            Mood.SLEEPY,
            ReplyExpression.resolve(Mood.HAPPY, "Goodnight, sleep well.", bedtimeMode = false),
        )
    }

    private fun settled(face: FaceState, mood: Mood): EyeMotion {
        val motion = EyeMotion()
        val state = FaceUiState(faceState = face, mood = mood, outputLevel = 0.4f)
        motion.reset(state, 1.2f)
        var t = 1.2f
        repeat(30) {
            t += 1f / 60f
            motion.step(1f / 60f, t, state)
        }
        return motion
    }
}
