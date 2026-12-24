package com.blinkbot.wear.wake

/**
 * Matches the straight "Nova" wake word and the common kid greetings around it.
 * Uses word boundaries so "innovation" and "november" do not trigger.
 */
object WakeWordMatcher {
    private val novaWord = Regex("""\bnova\b""")

    fun normalize(transcript: String): String {
        return transcript
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun matches(transcript: String, sensitivity: Float = 0.6f): Boolean {
        val text = normalize(transcript)
        if (text.isEmpty()) return false
        if (!novaWord.containsMatchIn(text)) return false

        val clamped = sensitivity.coerceIn(0f, 1f)
        // Higher sensitivity accepts shorter / noisier transcripts that still contain Nova.
        if (clamped >= 0.35f) return true

        val greetings = listOf(
            "nova",
            "hey nova",
            "hi nova",
            "hello nova",
            "good morning nova",
            "goodnight nova",
            "good night nova",
            "ok nova",
            "okay nova",
        )
        return greetings.any { text == it || text.startsWith("$it ") || text.endsWith(" $it") || text.contains(" $it ") }
    }
}
