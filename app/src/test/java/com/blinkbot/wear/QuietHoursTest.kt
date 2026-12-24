package com.blinkbot.wear

import com.blinkbot.wear.settings.QuietHours
import com.blinkbot.wear.settings.QuietHoursConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursTest {
    private val overnight = QuietHoursConfig(
        enabled = true,
        startMinuteOfDay = 19 * 60 + 30,
        endMinuteOfDay = 7 * 60,
        dimBrightness = 0.2f,
        maxVolumeFraction = 0.3f,
    )

    @Test
    fun overnightWindowCoversEveningAndMorning() {
        assertTrue(QuietHours.isActive(20 * 60, overnight))
        assertTrue(QuietHours.isActive(6 * 60 + 59, overnight))
        assertFalse(QuietHours.isActive(7 * 60, overnight))
        assertFalse(QuietHours.isActive(12 * 60, overnight))
        assertFalse(QuietHours.isActive(19 * 60 + 29, overnight))
        assertTrue(QuietHours.isActive(19 * 60 + 30, overnight))
    }

    @Test
    fun disabledQuietHoursNeverDim() {
        val decision = QuietHours.decide(22 * 60, overnight.copy(enabled = false))
        assertFalse(decision.active)
        assertEquals(1f, decision.brightness)
        assertEquals(1f, decision.volumeCap)
    }

    @Test
    fun parseAndFormatClock() {
        assertEquals(19 * 60 + 30, QuietHours.parseHhMm("19:30", 0))
        assertEquals("07:05", QuietHours.formatHhMm(7 * 60 + 5))
    }
}
