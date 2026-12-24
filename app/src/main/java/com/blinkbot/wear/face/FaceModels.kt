package com.blinkbot.wear.face

enum class FaceState {
    IDLE,
    LISTENING,
    THINKING,
    TALKING,
}

enum class Mood(val id: String) {
    NEUTRAL("neutral"),
    HAPPY("happy"),
    EXCITED("excited"),
    LAUGHING("laughing"),
    CURIOUS("curious"),
    SURPRISED("surprised"),
    SILLY("silly"),
    PROUD("proud"),
    SPOOKY("spooky"),
    SLEEPY("sleepy");

    companion object {
        val toolMoods: List<String> = entries.filter { it != NEUTRAL }.map { it.id }

        fun fromId(raw: String?): Mood {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == key } ?: NEUTRAL
        }
    }
}

enum class EyeColor(val id: String, val argb: Long) {
    AMBER("amber", 0xFFFFB020),
    CYAN("cyan", 0xFF3DDCFF),
    EMERALD("emerald", 0xFF3DFFB0),
    LAVENDER("lavender", 0xFFC9A0FF),
    CORAL("coral", 0xFFFF7A6E),
    GOLD("gold", 0xFFFFD56A),
    ROSE("rose", 0xFFFF8AD4),
    ICE("ice", 0xFFE8F6FF);

    companion object {
        fun fromId(raw: String?): EyeColor {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == key } ?: AMBER
        }
    }
}

data class TimerUi(
    val label: String,
    val totalSeconds: Int,
    val remainingSeconds: Int,
    val finished: Boolean = false,
) {
    val progress: Float
        get() = if (totalSeconds <= 0) 0f else (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
}

data class FaceUiState(
    val faceState: FaceState = FaceState.IDLE,
    val mood: Mood = Mood.NEUTRAL,
    val eyeColor: EyeColor = EyeColor.AMBER,
    val inputLevel: Float = 0f,
    val outputLevel: Float = 0f,
    val dimmed: Boolean = false,
    val timer: TimerUi? = null,
    val holdProgress: Float = 0f,
    val statusLine: String? = null,
)
