package com.blinkbot.wear

import com.blinkbot.wear.wake.WakeSensitivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WakeSensitivityTest {
    @Test
    fun higherSensitivityLowersTheTriggerThreshold() {
        val strict = WakeSensitivity.keywordsThreshold(0f)
        val eager = WakeSensitivity.keywordsThreshold(1f)
        val normal = WakeSensitivity.keywordsThreshold(0.6f)
        assertTrue(strict > normal)
        assertTrue(normal > eager)
        assertTrue(WakeSensitivity.keywordsScore(1f) > WakeSensitivity.keywordsScore(0f))
    }

    @Test
    fun bundledKeywordsCoverNovaGreetings() {
        val keywords = File("src/main/assets/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01/keywords.txt")
            .readText()
        listOf("NOVA", "HEY_NOVA", "HI_NOVA", "GOOD_MORNING_NOVA", "GOODNIGHT_NOVA").forEach { label ->
            assertTrue("missing $label", keywords.contains("@$label"))
        }
        assertTrue(keywords.contains("▁NO V A"))
    }

    @Test
    fun keywordsFileUsesSherpaBoostAndThresholdSyntax() {
        val lines = File("src/main/assets/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01/keywords.txt")
            .readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val linePattern = Regex("""^(\S+(?: \S+)*)(?: :([0-9]+(?:\.[0-9]+)?))?(?: #([0-9]+(?:\.[0-9]+)?))?(?: @([A-Z0-9_]+))?$""")
        lines.forEach { line ->
            assertTrue("bad keywords.txt line: $line", linePattern.matches(line))
            assertFalse("boost and threshold must not contain spaces: $line", line.contains(" : ") || line.contains(" # "))
        }
        val nova = lines.single { it.endsWith("@NOVA") }
        assertTrue(nova.startsWith("▁NO V A :2.8 #0.15 @NOVA"))
        val boost = nova.substringAfter(" :").substringBefore(" ").toFloat()
        val threshold = nova.substringAfter(" #").substringBefore(" ").toFloat()
        assertTrue(boost >= 2.8f)
        assertTrue(threshold <= 0.15f)
        assertTrue(WakeSensitivity.keywordsThreshold(0.6f) < 0.25f)
    }
}
