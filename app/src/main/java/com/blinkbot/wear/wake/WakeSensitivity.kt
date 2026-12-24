package com.blinkbot.wear.wake

/**
 * Maps the parent wake-sensitivity slider (0 = strict, 1 = eager) onto
 * Sherpa-ONNX keyword boosting and trigger threshold.
 *
 * The curve is a little more eager than Sherpa's 0.25 default so a bare
 * "Nova" still triggers at normal speaking distance. Per-keyword boosts in
 * keywords.txt raise the short two-syllable token further.
 */
object WakeSensitivity {
    fun keywordsThreshold(sensitivity: Float): Float {
        val s = sensitivity.coerceIn(0f, 1f)
        // Default 0.6 lands near 0.20, slightly below Sherpa's 0.25 recommendation.
        return (0.38f - s * 0.30f).coerceIn(0.08f, 0.40f)
    }

    fun keywordsScore(sensitivity: Float): Float {
        val s = sensitivity.coerceIn(0f, 1f)
        return 1.15f + s * 1.35f
    }
}
