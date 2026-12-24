package com.blinkbot.wear.face

/**
 * Keeps a cheerful spoken reply from landing on a worried-looking mood.
 * Bedtime still wins when the child is actually going to sleep.
 */
object ReplyExpression {
    private val positive = listOf(
        "feeling great",
        "feel great",
        "i'm great",
        "i am great",
        "doing great",
        "doing well",
        "i'm happy",
        "i am happy",
        "so happy",
        "great day",
        "wonderful",
        "i'm good",
        "i am good",
        "feeling good",
        "feeling happy",
    )

    private val bedtime = listOf("goodnight", "good night", "bedtime")

    fun isBedtime(transcript: String): Boolean {
        val text = transcript.lowercase()
        return bedtime.any { text.contains(it) }
    }

    fun isPositive(transcript: String): Boolean {
        val text = transcript.lowercase()
        return positive.any { text.contains(it) }
    }

    fun resolve(requested: Mood, transcript: String, bedtimeMode: Boolean): Mood {
        if (bedtimeMode || isBedtime(transcript)) return Mood.SLEEPY
        if (!isPositive(transcript)) return requested
        return when (requested) {
            Mood.HAPPY, Mood.EXCITED, Mood.LAUGHING, Mood.SILLY -> requested
            else -> Mood.HAPPY
        }
    }
}
