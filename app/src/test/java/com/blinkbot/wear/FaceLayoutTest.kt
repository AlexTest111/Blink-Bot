package com.blinkbot.wear

import com.blinkbot.wear.face.FaceLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceLayoutTest {
    @Test
    fun pixelWatchFaceKeepsEyesApartAndRingNearTheEdge() {
        val size = 384f
        assertEquals(0.225f * size, FaceLayout.eyeCenterOffset(size), 0.01f)
        assertEquals(-0.01f * size, FaceLayout.eyeCenterYOffset(size), 0.01f)
        assertEquals(0.195f * size, FaceLayout.eyeRadiusX(size), 0.01f)
        assertEquals(0.235f * size, FaceLayout.eyeRadiusY(size), 0.01f)
        assertTrue(FaceLayout.RING_RADIUS in 0.484f..0.492f)
        assertTrue(FaceLayout.RING_STROKE in 0.016f..0.024f)
        assertTrue(FaceLayout.ringStroke(size) >= 6f)
        assertEquals(FaceLayout.RING_RADIUS * size, FaceLayout.ringRadius(size), 0.01f)
        assertTrue(FaceLayout.glowGap(size) > size * 0.04f)
        assertTrue(FaceLayout.eyesFitInsideRing(size))
        assertTrue(FaceLayout.innerRingOuterRadius(size) < FaceLayout.ringInnerRadius(size) - 2f)
        val pulsedListeningInner = FaceLayout.ringRadius(size) - FaceLayout.ringStroke(size) * 1.26f / 2f
        assertTrue(FaceLayout.innerRingOuterRadius(size) < pulsedListeningInner - 2f)
        assertTrue(FaceLayout.innerRingStroke(size) < FaceLayout.ringStroke(size))
        assertTrue(FaceLayout.THINKING_DOT_RADIUS * size >= 9f)
        val inset = FaceLayout.ringInsetFraction(size)
        assertTrue(inset + 0.001f >= FaceLayout.RING_INSET_MIN)
        assertTrue(inset - 0.001f <= FaceLayout.RING_INSET_MAX)
    }

    @Test
    fun ringSitsInsideCanvasAlongTheOuterBezel() {
        val size = 384f
        val radius = FaceLayout.ringRadius(size)
        val halfStroke = FaceLayout.ringStroke(size) / 2f
        val outer = FaceLayout.ringOuterRadius(size)
        val inner = FaceLayout.ringInnerRadius(size)
        val cx = size / 2f
        assertTrue(FaceLayout.ringFitsCanvas(size))
        assertEquals(radius + halfStroke, outer, 0.01f)
        assertEquals(radius - halfStroke, inner, 0.01f)
        assertTrue(outer <= size / 2f)
        assertTrue(outer >= size / 2f - 1.0f)
        assertTrue(inner > 0f)
        assertTrue(cx - outer >= 0f)
        assertTrue(cx + outer <= size)
        assertTrue(cx - inner >= 0f)
        assertTrue(cx + inner <= size)
    }

    @Test
    fun listeningTicksGrowInwardFromTheBezelRing() {
        val size = 384f
        val quietOuter = FaceLayout.listeningTickOuter(size)
        val loudInner = FaceLayout.listeningTickInner(size, level = 1f, wobble = 1f)
        val quietInner = FaceLayout.listeningTickInner(size, level = 0f, wobble = 0.7f)
        assertEquals(FaceLayout.ringRadius(size), quietOuter, 0.01f)
        assertTrue(loudInner < quietOuter)
        assertTrue(quietInner < quietOuter)
        assertTrue(loudInner < quietInner)
        assertTrue(loudInner > 0f)
        assertTrue(quietOuter + FaceLayout.ringStroke(size) / 2f <= size / 2f)
        val cx = size / 2f
        assertTrue(cx - quietOuter >= 0f)
        assertTrue(cx + quietOuter <= size)
    }
}
