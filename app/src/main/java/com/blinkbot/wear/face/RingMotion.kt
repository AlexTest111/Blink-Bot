package com.blinkbot.wear.face

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One listening-only bezel sweep. Idle, thinking, and speaking draw no ring.
 * The sweep has a single rotation so the light stays one continuous motion.
 */
object RingMotion {
    const val LISTENING_DEGREES_PER_SEC = 100f

    data class Frame(
        val visible: Boolean,
        val baseAlpha: Float,
        val sweepAlpha: Float,
        val sweepDegrees: Float,
        val tailDegrees: Float,
        val rotationDeg: Float,
        val pulse: Float,
    )

    private val hidden = Frame(
        visible = false,
        baseAlpha = 0f,
        sweepAlpha = 0f,
        sweepDegrees = 0f,
        tailDegrees = 0f,
        rotationDeg = 0f,
        pulse = 0f,
    )

    fun frame(state: FaceState, time: Float, level: Float): Frame {
        if (state != FaceState.LISTENING) return hidden
        val energy = level.coerceIn(0f, 1f)
        val t = if (time.isFinite()) time.coerceAtLeast(0f) else 0f
        val glow = 0.5f + 0.5f * sin(t * 2.2f)
        return Frame(
            visible = true,
            baseAlpha = 0.50f + energy * 0.16f * glow,
            sweepAlpha = 0.78f + energy * 0.22f,
            sweepDegrees = 108f,
            tailDegrees = 64f,
            rotationDeg = t * LISTENING_DEGREES_PER_SEC,
            pulse = 0.06f + energy * 0.20f * glow,
        )
    }
}

/** Fades the listening ring in and out over [FADE_SECONDS] without allocating. */
object RingFade {
    const val FADE_SECONDS = 0.20f

    fun step(current: Float, listening: Boolean, dtSeconds: Float): Float {
        val target = if (listening) 1f else 0f
        val delta = dtSeconds.coerceAtLeast(0f) / FADE_SECONDS
        val now = current.coerceIn(0f, 1f)
        return if (now < target) min(target, now + delta) else max(target, now - delta)
    }
}
