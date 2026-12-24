package com.blinkbot.wear

import com.blinkbot.wear.wake.WakeWordMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordMatcherTest {
    @Test
    fun catchesNovaAndCommonGreetings() {
        assertTrue(WakeWordMatcher.matches("Nova"))
        assertTrue(WakeWordMatcher.matches("Hey Nova!"))
        assertTrue(WakeWordMatcher.matches("Hi Nova"))
        assertTrue(WakeWordMatcher.matches("Good morning Nova"))
        assertTrue(WakeWordMatcher.matches("Goodnight Nova"))
        assertTrue(WakeWordMatcher.matches("okay nova let's play"))
    }

    @Test
    fun ignoresLookalikeWords() {
        assertFalse(WakeWordMatcher.matches("innovation"))
        assertFalse(WakeWordMatcher.matches("november"))
        assertFalse(WakeWordMatcher.matches("hello there"))
    }
}
