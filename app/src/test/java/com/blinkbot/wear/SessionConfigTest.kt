package com.blinkbot.wear

import com.blinkbot.wear.realtime.SessionConfig
import com.blinkbot.wear.settings.ParentSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionConfigTest {
    @Test
    fun modelOrVoiceChangeResetsOnlyAnActiveSession() {
        val current = ParentSettings(voice = "coral", realtimeModel = "gpt-realtime-2.1-mini")
        assertFalse(
            SessionConfig.needsFreshSession(
                sessionOpen = false,
                activeModel = current.realtimeModel,
                activeVoice = current.voice,
                next = current.copy(realtimeModel = "gpt-realtime-2.1", voice = "sage"),
            ),
        )
        assertFalse(
            SessionConfig.needsFreshSession(
                sessionOpen = true,
                activeModel = current.realtimeModel,
                activeVoice = current.voice,
                next = current.copy(voiceInterrupt = "off"),
            ),
        )
        assertTrue(
            SessionConfig.needsFreshSession(
                sessionOpen = true,
                activeModel = current.realtimeModel,
                activeVoice = current.voice,
                next = current.copy(realtimeModel = "gpt-realtime-2.1"),
            ),
        )
        assertTrue(
            SessionConfig.needsFreshSession(
                sessionOpen = true,
                activeModel = current.realtimeModel,
                activeVoice = current.voice,
                next = current.copy(voice = "sage"),
            ),
        )
        assertFalse(
            SessionConfig.needsFreshSession(
                sessionOpen = true,
                activeModel = current.realtimeModel,
                activeVoice = current.voice,
                next = current.copy(turnPauseMs = 2000),
            ),
        )
        assertTrue(
            SessionConfig.needsTurnPauseUpdate(
                sessionOpen = true,
                activeTurnPauseMs = 1500,
                next = current.copy(turnPauseMs = 2000),
            ),
        )
        assertFalse(
            SessionConfig.needsTurnPauseUpdate(
                sessionOpen = false,
                activeTurnPauseMs = 1500,
                next = current.copy(turnPauseMs = 2000),
            ),
        )
    }
}
