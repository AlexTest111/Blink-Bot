package com.blinkbot.wear.face

/**
 * Face geometry as fractions of min(canvasWidth, canvasHeight).
 * Tuned for the Pixel Watch 2 384×384 round face so the large creature eyes
 * stay clear of each other. The listening ring sits on the circular bezel.
 * The timer and parent-hold rings use a thinner track just inside it.
 */
object FaceLayout {
    const val EYE_CENTER_X = 0.225f
    const val EYE_CENTER_Y = -0.01f
    const val EYE_RADIUS = 0.195f
    const val EYE_RADIUS_X = 0.195f
    const val EYE_RADIUS_Y = 0.235f
    const val GLOW_SCALE = 1.08f
    const val RING_RADIUS = 0.488f
    const val RING_STROKE = 0.020f
    const val RING_INSET_MIN = 0.010f
    const val RING_INSET_MAX = 0.016f
    const val INNER_RING_RADIUS = 0.456f
    const val INNER_RING_STROKE = 0.010f
    const val WAVEFORM_Y = 0.32f
    const val WAVEFORM_WIDTH = 0.46f
    const val THINKING_Y = 0.30f
    const val THINKING_DOT_RADIUS = 0.026f
    const val THINKING_DOT_GAP = 0.105f
    const val LISTENING_TICKS = 56

    fun sizeOf(width: Float, height: Float): Float = minOf(width, height)

    fun eyeCenterOffset(size: Float): Float = EYE_CENTER_X * size

    fun eyeCenterYOffset(size: Float): Float = EYE_CENTER_Y * size

    fun eyeRadius(size: Float): Float = EYE_RADIUS_X * size

    fun eyeRadiusX(size: Float): Float = EYE_RADIUS_X * size

    fun eyeRadiusY(size: Float): Float = EYE_RADIUS_Y * size

    fun glowRadius(size: Float): Float = eyeRadius(size) * GLOW_SCALE

    fun ringRadius(size: Float): Float = RING_RADIUS * size

    fun ringStroke(size: Float): Float = RING_STROKE * size

    fun ringOuterRadius(size: Float): Float = ringRadius(size) + ringStroke(size) / 2f

    fun ringInnerRadius(size: Float): Float = ringRadius(size) - ringStroke(size) / 2f

    fun innerRingRadius(size: Float): Float = INNER_RING_RADIUS * size

    fun innerRingStroke(size: Float): Float = INNER_RING_STROKE * size

    fun innerRingOuterRadius(size: Float): Float = innerRingRadius(size) + innerRingStroke(size) / 2f

    fun innerRingInnerRadius(size: Float): Float = innerRingRadius(size) - innerRingStroke(size) / 2f

    /** Black gap between the two eyeballs. Positive means the eyes do not touch. */
    fun glowGap(size: Float): Float = 2f * (eyeCenterOffset(size) - eyeRadiusX(size))

    fun ringInsetFraction(size: Float): Float {
        val canvasRadius = size / 2f
        return (canvasRadius - ringRadius(size)) / size
    }

    fun ringFitsCanvas(size: Float): Boolean {
        val outer = ringOuterRadius(size)
        return outer <= size / 2f + 0.01f && ringInnerRadius(size) > 0f
    }

    fun eyesFitInsideRing(size: Float): Boolean {
        val outerX = eyeCenterOffset(size) + eyeRadiusX(size)
        val outerY = kotlin.math.abs(eyeCenterYOffset(size)) + eyeRadiusY(size)
        return outerX < innerRingInnerRadius(size) && outerY < innerRingInnerRadius(size)
    }

    fun listeningTickLength(size: Float, level: Float, wobble: Float): Float {
        val amp = 0.28f + level.coerceIn(0f, 1f) * 0.72f
        return size * 0.046f * amp * wobble.coerceIn(0.45f, 1.15f)
    }

    fun listeningTickOuter(size: Float): Float = ringRadius(size)

    fun listeningTickInner(size: Float, level: Float, wobble: Float): Float {
        val inner = listeningTickOuter(size) - listeningTickLength(size, level, wobble)
        return inner.coerceAtLeast(size * 0.40f)
    }
}
