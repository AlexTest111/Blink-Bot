package com.blinkbot.wear

import com.blinkbot.wear.memory.GameHistoryStore
import com.blinkbot.wear.memory.MemoryStore
import com.blinkbot.wear.server.ParentBackend
import com.blinkbot.wear.server.SettingsApi
import com.blinkbot.wear.settings.ParentSettings
import com.blinkbot.wear.settings.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsApiTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun rejectsMissingPinAndSavesSettingsAfterLogin() {
        val backend = FakeBackend(folder)
        val api = SettingsApi(backend)

        val denied = api.handle("GET", "/api/status", emptyMap(), "")
        assertEquals(401, denied.status)

        val login = api.handle("POST", "/api/login", emptyMap(), """{"pin":"2468"}""")
        assertEquals(200, login.status)
        assertTrue(login.setCookie!!.contains("blink_pin=2468"))

        val headers = mapOf("Cookie" to "blink_pin=2468")
        val saved = api.handle(
            "POST",
            "/api/settings",
            headers,
            """{"voice":"verse","eyeColor":"cyan","wakeSensitivity":0.8,"silenceTimeoutSeconds":15,"bluetoothKeepAlive":false,"quietHoursEnabled":true,"quietHoursStart":"20:00","quietHoursEnd":"06:30","quietDimBrightness":0.2,"quietMaxVolume":0.3,"customPromptAdditions":"Loves trains","parentPin":"1357","kioskEnabled":true,"wakeEngine":"sherpa","porcupineAccessKey":"","realtimeModel":"gpt-realtime-2.1","voiceInterrupt":"off"}""",
        )
        assertEquals(200, saved.status)
        assertEquals("verse", backend.settings.voice)
        assertEquals("cyan", backend.settings.eyeColor)
        assertEquals("1357", backend.settings.parentPin)
        assertEquals("gpt-realtime-2.1", backend.settings.realtimeModel)
        assertEquals("off", backend.settings.voiceInterrupt)
        assertTrue(saved.body.contains("\"realtimeModel\": \"gpt-realtime-2.1\"") || saved.body.contains("\"realtimeModel\":\"gpt-realtime-2.1\""))
        assertTrue(saved.body.contains("verse"))
        assertTrue(saved.body.contains("off"))

        val key = api.handle("POST", "/api/key", mapOf("X-Blink-Pin" to "1357"), """{"apiKey":"sk-test-123456"}""")
        assertEquals(200, key.status)
        assertEquals("sk-test-123456", backend.key)
        assertFalse(key.body.contains("sk-test-123456"))
    }

    @Test
    fun statusIncludesConfiguredAndConfirmedModelVoice() {
        val backend = FakeBackend(folder)
        backend.statusModel = "gpt-realtime-2.1"
        backend.statusVoice = "sage"
        backend.confirmedModel = "gpt-realtime-2.1"
        backend.confirmedVoice = "sage"
        backend.statusInterrupt = "on"
        backend.lastError = "websocket failure status=401"
        backend.sessionConfigured = true
        val api = SettingsApi(backend)
        val status = api.handle("GET", "/api/status", mapOf("X-Blink-Pin" to "2468"), "")
        assertEquals(200, status.status)
        assertTrue(status.body.contains("configuredModel"))
        assertTrue(status.body.contains("gpt-realtime-2.1"))
        assertTrue(status.body.contains("configuredVoice"))
        assertTrue(status.body.contains("sage"))
        assertTrue(status.body.contains("confirmedModel"))
        assertTrue(status.body.contains("confirmedVoice"))
        assertTrue(status.body.contains("voiceInterrupt"))
        assertTrue(status.body.contains("\"on\"") || status.body.contains("on"))
        assertTrue(status.body.contains("lastError"))
        assertTrue(status.body.contains("websocket failure status=401"))
        assertTrue(status.body.contains("sessionConfigured"))
        assertTrue(status.body.contains("true"))
    }

    @Test
    fun settingsSavePersistsCustomModelVoiceAndInterruptAndKeepsOmittedFields() {
        val backend = FakeBackend(folder)
        val api = SettingsApi(backend)
        val headers = mapOf("X-Blink-Pin" to "2468")
        val custom = api.handle(
            "POST",
            "/api/settings",
            headers,
            """{"voice":"shimmer","eyeColor":"amber","wakeSensitivity":0.6,"silenceTimeoutSeconds":12,"bluetoothKeepAlive":true,"quietHoursEnabled":false,"quietHoursStart":"19:30","quietHoursEnd":"07:00","quietDimBrightness":0.18,"quietMaxVolume":0.35,"customPromptAdditions":"","parentPin":"2468","kioskEnabled":true,"wakeEngine":"sherpa","porcupineAccessKey":"","realtimeModel":"gpt-4o-realtime-preview","voiceInterrupt":"on","turnPauseMs":2500}""",
        )
        assertEquals(200, custom.status)
        assertEquals("shimmer", backend.settings.voice)
        assertEquals("gpt-4o-realtime-preview", backend.settings.realtimeModel)
        assertEquals("on", backend.settings.voiceInterrupt)
        assertEquals(2500, backend.settings.turnPauseMs)

        val omitted = api.handle(
            "POST",
            "/api/settings",
            headers,
            """{"eyeColor":"cyan","wakeSensitivity":0.6,"silenceTimeoutSeconds":12,"bluetoothKeepAlive":true,"quietHoursEnabled":false,"quietHoursStart":"19:30","quietHoursEnd":"07:00","quietDimBrightness":0.18,"quietMaxVolume":0.35,"customPromptAdditions":"","parentPin":"2468","kioskEnabled":true,"wakeEngine":"sherpa","porcupineAccessKey":""}""",
        )
        assertEquals(200, omitted.status)
        assertEquals("shimmer", backend.settings.voice)
        assertEquals("gpt-4o-realtime-preview", backend.settings.realtimeModel)
        assertEquals("on", backend.settings.voiceInterrupt)
        assertEquals(2500, backend.settings.turnPauseMs)
        assertEquals("cyan", backend.settings.eyeColor)

        val clamped = api.handle(
            "POST",
            "/api/settings",
            headers,
            """{"voice":"shimmer","eyeColor":"cyan","wakeSensitivity":0.6,"silenceTimeoutSeconds":12,"bluetoothKeepAlive":true,"quietHoursEnabled":false,"quietHoursStart":"19:30","quietHoursEnd":"07:00","quietDimBrightness":0.18,"quietMaxVolume":0.35,"customPromptAdditions":"","parentPin":"2468","kioskEnabled":true,"wakeEngine":"sherpa","porcupineAccessKey":"","realtimeModel":"gpt-4o-realtime-preview","voiceInterrupt":"on","turnPauseMs":200}""",
        )
        assertEquals(200, clamped.status)
        assertEquals(700, backend.settings.turnPauseMs)
        assertEquals(1500, ParentSettings().turnPauseMs)
    }

    @Test
    fun parentPageShowsLiveModelVoiceAndSavesPresetWithoutCustomOverride() {
        val api = SettingsApi(FakeBackend(folder))
        val page = api.handle("GET", "/", emptyMap(), "")
        assertEquals(200, page.status)
        assertTrue(page.body.contains("id=\"liveModel\""))
        assertTrue(page.body.contains("id=\"liveVoice\""))
        assertTrue(page.body.contains("id=\"liveInterrupt\""))
        assertTrue(page.body.contains("id=\"liveError\""))
        assertTrue(page.body.contains("id=\"livePrompt\""))
        assertTrue(page.body.contains("(prompt active)"))
        assertTrue(page.body.contains("(prompt NOT applied!)"))
        assertTrue(page.body.contains("marin"))
        assertTrue(page.body.contains("cedar"))
        assertTrue(page.body.contains("Pause before Nova replies"))
        assertTrue(page.body.contains("id=\"turnPauseMs\""))
        assertTrue(page.body.contains("1.5s (default)"))
        assertTrue(page.body.contains("OpenAI confirmed"))
        assertTrue(page.body.contains("function selectedRealtimeModel()"))
        assertTrue(page.body.contains("if (preset === \"custom\") return custom;"))
        assertTrue(page.body.contains("voiceInterrupt:document.getElementById(\"voiceInterrupt\").value||\"on\""))
        assertTrue(page.body.contains("Saved. Model "))
        assertTrue(page.body.contains("label class=\"check\""))
        assertTrue(page.body.contains("id=\"eyeSwatches\""))
        assertTrue(page.body.contains("id=\"eyeColor\" type=\"hidden\""))
        assertTrue(page.body.contains("id=\"statusBattery\""))
        assertTrue(page.body.contains("id=\"statusWifi\""))
        assertTrue(page.body.contains("id=\"statusSpeaker\""))
        assertTrue(page.body.contains("id=\"statusFace\""))
        assertTrue(page.body.contains("id=\"statusUrl\""))
        assertTrue(page.body.contains("id=\"memoryList\""))
        assertTrue(page.body.contains("id=\"gameList\""))
        assertTrue(page.body.contains("id=\"bluetoothKeepAlive\""))
        assertTrue(page.body.contains("id=\"kioskEnabled\""))
        assertTrue(page.body.contains("id=\"quietHoursEnabled\""))
        assertTrue(page.body.contains("id=\"turnPauseMs\""))
        assertTrue(page.body.contains("id=\"voiceInterrupt\""))
        assertTrue(page.body.contains("id=\"parentPin\""))
        assertTrue(page.body.contains("confirm(\"Clear every saved memory?"))
        assertTrue(page.body.contains("confirm(\"Clear the whole game history?"))
        assertTrue(page.body.contains("button.quiet"))
        assertTrue(page.body.contains("#3ddcff"))
        assertFalse(page.body.contains("JSON.stringify(status,null,2)"))
        assertFalse(page.body.contains("<pre id=\"status\">"))
        assertEquals("on", ParentSettings().voiceInterrupt)
        assertTrue(ParentSettings(voiceInterrupt = "").sanitized().voiceInterruptEnabled())
    }

    @Test
    fun memoriesEndpointRoundTrip() {
        val backend = FakeBackend(folder)
        val api = SettingsApi(backend)
        val headers = mapOf("X-Blink-Pin" to "2468")
        backend.memoryStore.save("favorites", "animal", "otter")
        val listed = api.handle("GET", "/api/memories", headers, "")
        assertEquals(200, listed.status)
        assertTrue(listed.body.contains("otter"))
        val cleared = api.handle("DELETE", "/api/memories", headers, "")
        assertEquals(200, cleared.status)
        assertTrue(backend.memoryStore.getMemories().isEmpty())
    }

    @Test
    fun stopActiveSessionRequiresPinAndStopsTheBackend() {
        val backend = FakeBackend(folder)
        val api = SettingsApi(backend)
        val denied = api.handle("POST", "/api/session/stop", emptyMap(), "")
        assertEquals(401, denied.status)
        assertFalse(backend.stopped)

        val stopped = api.handle("POST", "/api/session/stop", mapOf("X-Blink-Pin" to "2468"), "")
        assertEquals(200, stopped.status)
        assertTrue(backend.stopped)
    }

    private class FakeBackend(folder: TemporaryFolder) : ParentBackend {
        var settings = ParentSettings()
        var key = ""
        var statusModel = "gpt-realtime-2.1-mini"
        var statusVoice = "coral"
        var confirmedModel = ""
        var confirmedVoice = ""
        var statusInterrupt = "on"
        var lastError = ""
        var sessionConfigured = false
        val memoryStore = MemoryStore(folder.newFile("mem.json"))
        val gameStore = GameHistoryStore(folder.newFile("games.json"))
        override fun settings(): ParentSettings = settings
        override fun updateSettings(settings: ParentSettings) {
            this.settings = settings
        }
        override fun apiKey(): String = key
        override fun setApiKey(key: String) {
            this.key = key
        }
        override fun status(): WatchStatus = WatchStatus(
            batteryPercent = 88,
            charging = true,
            wifiIp = "192.168.1.20",
            bluetoothSpeaker = "Mini Speaker",
            faceState = "IDLE",
            mood = "neutral",
            wakeEngine = "sherpa-onnx · listening",
            hasApiKey = key.isNotBlank(),
            settingsUrl = "http://192.168.1.20:8080",
            quietHoursActive = false,
            configuredModel = statusModel,
            configuredVoice = statusVoice,
            confirmedModel = confirmedModel,
            confirmedVoice = confirmedVoice,
            voiceInterrupt = statusInterrupt,
            lastError = lastError,
            sessionConfigured = sessionConfigured,
        )
        override fun memories(): MemoryStore = memoryStore
        override fun games(): GameHistoryStore = gameStore
        var stopped = false
        override fun stopActiveSession() {
            stopped = true
        }
    }
}
