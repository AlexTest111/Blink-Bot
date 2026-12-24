package com.blinkbot.wear

import com.blinkbot.wear.realtime.RealtimeProtocol
import com.blinkbot.wear.realtime.RealtimeServerEvent
import com.blinkbot.wear.realtime.SilenceTimeout
import com.blinkbot.wear.settings.ParentSettings
import com.blinkbot.wear.tools.ToolSchemas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class RealtimeProtocolTest {
    @Test
    fun sessionUpdateKeepsStaticModelVoiceAndTools() {
        val json = RealtimeProtocol.sessionUpdate(
            instructions = "You are Nova.",
            voice = "sage",
            toolsJson = ToolSchemas.definitions(),
        )
        assertFalse(json.contains("\"model\""))
        assertTrue(json.contains("\"voice\":\"sage\""))
        assertTrue(json.contains("set_expression"))
        assertTrue(json.contains("lookup_pokemon"))
        assertTrue(json.contains("web_search"))
        assertTrue(json.contains("\"type\":\"function\""))
        assertTrue(json.contains("\"name\":\"set_expression\""))
        assertTrue(json.contains("\"parameters\""))
        assertTrue(json.contains("audio/pcm"))
        assertTrue(json.contains("\"rate\":24000"))
        assertTrue(json.contains("\"type\":\"realtime\""))
        assertTrue(json.contains("\"output_modalities\":[\"audio\"]"))
        assertTrue(json.contains("\"tool_choice\":\"auto\""))
        assertTrue(json.contains("\"threshold\":0.55"))
        assertTrue(json.contains("\"interrupt_response\":false"))
        assertTrue(json.contains("\"prefix_padding_ms\":400"))
        assertTrue(json.contains("\"silence_duration_ms\":1500"))
        assertTrue(RealtimeProtocol.VOICES.contains("marin"))
        assertTrue(RealtimeProtocol.VOICES.contains("cedar"))
        assertTrue(RealtimeProtocol.VOICES.contains("echo"))
        assertEquals("""{"type":"input_audio_buffer.clear"}""", RealtimeProtocol.clearInputAudioBuffer())
        assertEquals(json, RealtimeProtocol.sessionUpdate("You are Nova.", "sage", ToolSchemas.definitions()))
        assertEquals(
            "wss://api.openai.com/v1/realtime?model=gpt-realtime-2.1",
            RealtimeProtocol.websocketUrl("gpt-realtime-2.1"),
        )
        assertEquals(RealtimeProtocol.MODEL, RealtimeProtocol.sanitizeModel("not a model"))
        assertFalse(RealtimeProtocol.isLegacyBetaModel("gpt-realtime-2.1-mini"))
        assertTrue(RealtimeProtocol.isLegacyBetaModel("gpt-4o-mini-realtime-preview"))
        assertTrue(RealtimeProtocol.isLegacyBetaModel("gpt-4o-realtime-preview"))
    }

    @Test
    fun legacyBetaSessionUpdateUsesPreviewSchemaAndCustomPause() {
        val json = RealtimeProtocol.sessionUpdate(
            instructions = "You are Nova.",
            voice = "sage",
            toolsJson = ToolSchemas.definitions(),
            model = "gpt-4o-mini-realtime-preview",
            turnPauseMs = 2000,
        )
        assertTrue(json.contains("\"modalities\":[\"audio\",\"text\"]"))
        assertTrue(json.contains("\"voice\":\"sage\""))
        assertTrue(json.contains("\"input_audio_format\":\"pcm16\""))
        assertTrue(json.contains("\"output_audio_format\":\"pcm16\""))
        assertTrue(json.contains("\"silence_duration_ms\":2000"))
        assertTrue(json.contains("\"interrupt_response\":false"))
        assertTrue(json.contains("\"create_response\":true"))
        assertFalse(json.contains("\"output_modalities\""))
        assertFalse(json.contains("\"type\":\"realtime\""))
        assertFalse(json.contains("\"model\""))
        assertEquals(1500, RealtimeProtocol.DEFAULT_TURN_PAUSE_MS)
        assertEquals(700, RealtimeProtocol.sanitizeTurnPauseMs(100))
        assertEquals(3000, RealtimeProtocol.sanitizeTurnPauseMs(9000))
        assertEquals(1500, ParentSettings().turnPauseMs)
        assertEquals(700, ParentSettings(turnPauseMs = 200).sanitized().turnPauseMs)
        assertEquals(3000, ParentSettings(turnPauseMs = 4500).sanitized().turnPauseMs)
    }

    @Test
    fun parsesConfirmedModelAndVoiceFromSessionEvents() {
        val created = RealtimeProtocol.parse(
            """{"type":"session.created","session":{"id":"sess_1","model":"gpt-realtime-2.1","audio":{"output":{"voice":"sage"}}}}""",
        ) as RealtimeServerEvent.SessionCreated
        assertEquals("sess_1", created.sessionId)
        assertEquals("gpt-realtime-2.1", created.model)
        assertEquals("sage", created.voice)

        val beta = RealtimeProtocol.parse(
            """{"type":"session.created","session":{"id":"sess_beta","model":"gpt-4o-mini-realtime-preview","voice":"coral"}}""",
        ) as RealtimeServerEvent.SessionCreated
        assertEquals("sess_beta", beta.sessionId)
        assertEquals("gpt-4o-mini-realtime-preview", beta.model)
        assertEquals("coral", beta.voice)

        val updated = RealtimeProtocol.parse(
            """{"type":"session.updated","session":{"model":"gpt-realtime-2.1-mini","voice":"verse"}}""",
        ) as RealtimeServerEvent.SessionUpdated
        assertEquals("gpt-realtime-2.1-mini", updated.model)
        assertEquals("verse", updated.voice)
    }

    @Test
    fun parsesAudioDeltaAndFunctionCall() {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val delta = """{"type":"response.output_audio.delta","item_id":"item_1","delta":"${Base64.getEncoder().encodeToString(pcm)}"}"""
        val audio = RealtimeProtocol.parse(delta) as RealtimeServerEvent.AudioDelta
        assertEquals("item_1", audio.itemId)
        assertTrue(audio.pcm.contentEquals(pcm))

        val done = """
            {"type":"response.done","response":{"status":"completed","output":[
              {"type":"function_call","name":"set_expression","call_id":"call_9","arguments":"{\"mood\":\"happy\"}"}
            ]}}
        """.trimIndent()
        val parsed = RealtimeProtocol.parse(done) as RealtimeServerEvent.ResponseDone
        assertEquals("completed", parsed.status)
        assertEquals("set_expression", parsed.functionCalls.single().name)
        assertEquals("call_9", parsed.functionCalls.single().callId)
    }

    @Test
    fun truncateAudioEndMsIsClampedToReceivedAudio() {
        assertEquals(null, RealtimeProtocol.truncateEndMs(playedMs = 0, receivedAudioMs = 7850))
        assertEquals(null, RealtimeProtocol.truncateEndMs(playedMs = 1200, receivedAudioMs = 0))
        assertEquals(7850, RealtimeProtocol.truncateEndMs(playedMs = 15870, receivedAudioMs = 7850))
        assertEquals(1200, RealtimeProtocol.truncateEndMs(playedMs = 1200, receivedAudioMs = 7850))
        assertEquals(1000, RealtimeProtocol.pcmDurationMs(48_000))
        val clamped = RealtimeProtocol.truncateEndMs(15870, 7850)!!
        assertTrue(RealtimeProtocol.truncate("item_1", clamped).contains("\"audio_end_ms\":7850"))
    }

    @Test
    fun silenceTimeoutWaitsForPlaybackDrain() {
        val timeout = SilenceTimeout(12_000)
        timeout.onSessionStarted()
        timeout.onAssistantPlaybackStarted()
        assertFalse(timeout.shouldDisconnect(20_000))
        timeout.onAssistantPlaybackDrained(20_000)
        assertFalse(timeout.shouldDisconnect(31_000))
        assertTrue(timeout.shouldDisconnect(32_000))
        timeout.onUserSpeech()
        assertFalse(timeout.shouldDisconnect(50_000))
    }
}
