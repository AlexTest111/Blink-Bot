package com.blinkbot.wear.settings

data class QuietHoursConfig(
    val enabled: Boolean = false,
    val startMinuteOfDay: Int = 19 * 60 + 30,
    val endMinuteOfDay: Int = 7 * 60,
    val dimBrightness: Float = 0.18f,
    val maxVolumeFraction: Float = 0.35f,
)

data class QuietHoursDecision(
    val active: Boolean,
    val brightness: Float,
    val volumeCap: Float,
)

object QuietHours {
    fun isActive(minuteOfDay: Int, config: QuietHoursConfig): Boolean {
        if (!config.enabled) return false
        val now = minuteOfDay.mod(24 * 60)
        val start = config.startMinuteOfDay.mod(24 * 60)
        val end = config.endMinuteOfDay.mod(24 * 60)
        if (start == end) return true
        return if (start < end) {
            now in start until end
        } else {
            now >= start || now < end
        }
    }

    fun decide(minuteOfDay: Int, config: QuietHoursConfig): QuietHoursDecision {
        val active = isActive(minuteOfDay, config)
        return if (active) {
            QuietHoursDecision(
                active = true,
                brightness = config.dimBrightness.coerceIn(0.05f, 1f),
                volumeCap = config.maxVolumeFraction.coerceIn(0.05f, 1f),
            )
        } else {
            QuietHoursDecision(active = false, brightness = 1f, volumeCap = 1f)
        }
    }

    fun parseHhMm(value: String, fallbackMinute: Int): Int {
        val parts = value.trim().split(":")
        if (parts.size != 2) return fallbackMinute
        val hour = parts[0].toIntOrNull() ?: return fallbackMinute
        val minute = parts[1].toIntOrNull() ?: return fallbackMinute
        if (hour !in 0..23 || minute !in 0..59) return fallbackMinute
        return hour * 60 + minute
    }

    fun formatHhMm(minuteOfDay: Int): String {
        val normalized = minuteOfDay.mod(24 * 60)
        val hour = normalized / 60
        val minute = normalized % 60
        return "%02d:%02d".format(hour, minute)
    }
}
