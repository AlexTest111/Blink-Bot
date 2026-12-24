package com.blinkbot.wear.realtime

import com.blinkbot.wear.settings.ParentSettings

/**
 * OpenAI binds the model to the WebSocket URL and locks the voice after a
 * session starts speaking, so a model or voice change needs a fresh session.
 */
object SessionConfig {
    fun needsFreshSession(
        sessionOpen: Boolean,
        activeModel: String?,
        activeVoice: String?,
        next: ParentSettings,
    ): Boolean {
        if (!sessionOpen) return false
        return activeModel != next.realtimeModel || activeVoice != next.voice
    }

    fun needsTurnPauseUpdate(
        sessionOpen: Boolean,
        activeTurnPauseMs: Int?,
        next: ParentSettings,
    ): Boolean {
        if (!sessionOpen) return false
        return activeTurnPauseMs != next.turnPauseMs
    }
}
