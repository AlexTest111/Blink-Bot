package com.blinkbot.wear.face

import kotlin.math.max

/**
 * Lid covers as fractions of the eye. Happy eyes stay open with a light
 * lower-lid smile. Inner corners are not tilted down, which reads as worried.
 */
object EyelidShape {
    data class Lids(
        val upperCover: Float,
        val lowerCover: Float,
        val tiltDegrees: Float,
        val smileCurve: Float,
    ) {
        /** Open eye between the lids. 1 is fully open. */
        val aperture: Float
            get() = (1f - upperCover - lowerCover).coerceIn(0f, 1f)

        val squinting: Boolean
            get() = aperture < 0.62f || upperCover > 0.22f || lowerCover > 0.36f
    }

    fun fromPose(pose: EyePose): Lids {
        val blink = pose.blink.coerceIn(0f, 1f)
        val upper = max(pose.upperLid.coerceIn(0f, 1f), blink)
        val lowerBase = pose.lowerLid.coerceIn(0f, 1f)
        val lower = if (blink > 0.72f) max(lowerBase, blink) else lowerBase
        val smileCurve = if (pose.smile >= 0.55f && blink < 0.35f) 0.16f else 0.06f
        return Lids(
            upperCover = upper,
            lowerCover = lower,
            tiltDegrees = 0f,
            smileCurve = smileCurve,
        )
    }
}
