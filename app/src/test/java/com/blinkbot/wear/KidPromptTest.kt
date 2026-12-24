package com.blinkbot.wear

import com.blinkbot.wear.realtime.KidPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KidPromptTest {
    @Test
    fun basePromptKeepsMediaRecommendationsKidSafe() {
        val prompt = KidPrompt.BASE
        assertTrue(prompt.contains("ages 4 to 6"))
        assertTrue(prompt.contains("MEDIA & RECOMMENDATIONS"))
        assertTrue(prompt.contains("TV-Y"))
        assertTrue(prompt.contains("TV-Y7"))
        assertTrue(prompt.contains("G-rated"))
        assertTrue(prompt.contains("Bluey"))
        assertTrue(prompt.contains("NEVER recommend adult or teen sitcoms"))
        assertTrue(prompt.contains("PG-13"))
        assertTrue(prompt.contains("TV-MA"))
        assertTrue(prompt.contains("MUST call web_search first"))
        assertTrue(prompt.contains("NEVER announce tool calls or searches"))
        assertTrue(prompt.contains("Let me look that up"))
        assertTrue(prompt.contains("Hold on while I search"))
        assertTrue(prompt.contains("NO spoken preface"))
        assertTrue(prompt.contains("1 to 2 short, warm sentences"))
        assertTrue(prompt.contains("unless the child specifically asks for a story"))
        assertTrue(prompt.contains("25 to 30 words"))
        assertTrue(prompt.contains("Ooh, what a great question!"))
        assertTrue(prompt.contains("Only ask a follow-up question occasionally"))
        val instructions = KidPrompt.sessionInstructions("No saved memories yet.", "")
        assertTrue(instructions.contains("MEDIA & RECOMMENDATIONS"))
        assertTrue(instructions.contains("NEVER announce tool calls or searches"))
    }

    @Test
    fun novaIsAFriendAndNeverClaimsToLiveInAWatch() {
        val prompt = KidPrompt.BASE
        assertTrue(prompt.contains("warm, playful, curious buddy and friend"))
        assertFalse(prompt.contains("You live in a small round watch"))
        assertFalse(prompt.contains("little watch"))
        assertFalse(prompt.contains("wrist"))
        assertFalse(prompt.contains("glowing eyes"))
        assertTrue(prompt.contains("Never say you live inside a watch, are a watch, or are stuck in a device"))
        assertTrue(prompt.contains("When asked how you're doing, answer naturally like a cheerful friend"))
        val instructions = KidPrompt.sessionInstructions("No saved memories yet.", "")
        assertFalse(instructions.contains("You live in a small round watch"))
        assertFalse(instructions.contains("FROM THIS WATCH"))
        assertTrue(instructions.contains("Never say you live inside a watch"))
    }

    @Test
    fun storiesAreCompleteUnlessTheChildAsksForChoices() {
        val prompt = KidPrompt.BASE
        assertTrue(prompt.contains("complete kid-friendly story from beginning to end"))
        assertTrue(prompt.contains("real ending"))
        assertTrue(prompt.contains("Do not pause the story to ask what should happen next"))
        assertTrue(prompt.contains("unless the child explicitly asks for a choose-your-own-adventure"))
        assertTrue(prompt.contains("Only when the child explicitly asks for that kind of story"))
        assertFalse(prompt.contains("Interactive stories can run about 3 to 5 minutes"))
        assertFalse(prompt.contains("Pause every few sentences with a fun two-option choice."))
        val instructions = KidPrompt.sessionInstructions("No saved memories yet.", "")
        assertTrue(instructions.contains("complete kid-friendly story from beginning to end"))
    }

    @Test
    fun cheerfulRepliesAskForAHappyExpression() {
        val prompt = KidPrompt.BASE
        assertTrue(prompt.contains("feeling great"))
        assertTrue(prompt.contains("call set_expression with happy or excited"))
        assertTrue(prompt.contains("Never use curious, proud, spooky, or sleepy for a cheerful answer"))
    }
}
