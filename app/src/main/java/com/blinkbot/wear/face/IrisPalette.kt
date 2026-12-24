package com.blinkbot.wear.face

/**
 * Jewel-toned iris colors derived from the parent Settings [EyeColor].
 * Values are opaque ARGB longs so unit tests can check the palette without Compose.
 */
data class IrisSwatch(
    val limbalRing: Long,
    val irisDeep: Long,
    val irisMid: Long,
    val irisBounce: Long,
    val lash: Long,
    val brow: Long,
    val lashSheen: Long,
)

object IrisPalette {
    const val LIMBAL_LUMA = 0.28f
    const val DEEP_LUMA = 0.45f
    const val BOUNCE_WHITE = 0.50f
    const val LASH_ARGB = 0xFF141824
    const val SCLERA_CENTER = 0xFFF5F8FA
    const val SCLERA_DOME = 0xFFE6EDF2
    const val SCLERA_MID = 0xFF8F9AA6
    const val SCLERA_EDGE = 0xFF2A3038
    const val SCLERA_RIM = 0xFF0D1014
    const val PUPIL = 0xFF05070B

    fun from(eyeColor: EyeColor): IrisSwatch = fromArgb(eyeColor.argb)

    fun fromArgb(argb: Long): IrisSwatch {
        val mid = argb or 0xFF000000
        val limbal = scaleRgb(mid, LIMBAL_LUMA)
        val deep = scaleRgb(mid, DEEP_LUMA)
        val bounce = lerpRgb(mid, 0xFFFFFFFF, BOUNCE_WHITE)
        val brow = lerpRgb(mid, 0xFFE8EEF8, 0.55f)
        val sheen = lerpRgb(mid, 0xFFFFFFFF, 0.22f)
        return IrisSwatch(
            limbalRing = limbal,
            irisDeep = deep,
            irisMid = mid,
            irisBounce = bounce,
            lash = LASH_ARGB,
            brow = brow,
            lashSheen = sheen,
        )
    }

    fun luminance(argb: Long): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun scaleRgb(argb: Long, scale: Float): Long {
        val a = (argb shr 24) and 0xFF
        val r = ((((argb shr 16) and 0xFF) * scale).toInt()).coerceIn(0, 255)
        val g = ((((argb shr 8) and 0xFF) * scale).toInt()).coerceIn(0, 255)
        val b = (((argb and 0xFF) * scale).toInt()).coerceIn(0, 255)
        return (a shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun lerpRgb(from: Long, to: Long, t: Float): Long {
        val u = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Long {
            val a = ((from shr shift) and 0xFF).toInt()
            val b = ((to shr shift) and 0xFF).toInt()
            return (a + ((b - a) * u).toInt()).coerceIn(0, 255).toLong()
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
