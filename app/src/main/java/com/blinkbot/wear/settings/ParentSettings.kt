package com.blinkbot.wear.settings

import com.blinkbot.wear.face.EyeColor
import com.blinkbot.wear.realtime.RealtimeProtocol
import kotlinx.serialization.Serializable

@Serializable
data class ParentSettings(
    val voice: String = "coral",
    val eyeColor: String = "amber",
    val wakeSensitivity: Float = 0.6f,
    val silenceTimeoutSeconds: Int = 12,
    val bluetoothKeepAlive: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: String = "19:30",
    val quietHoursEnd: String = "07:00",
    val quietDimBrightness: Float = 0.18f,
    val quietMaxVolume: Float = 0.35f,
    val customPromptAdditions: String = "",
    val parentPin: String = "2468",
    val kioskEnabled: Boolean = true,
    val wakeEngine: String = "sherpa",
    val porcupineAccessKey: String = "",
    val realtimeModel: String = RealtimeProtocol.MODEL,
    val voiceInterrupt: String = "on",
    val turnPauseMs: Int = RealtimeProtocol.DEFAULT_TURN_PAUSE_MS,
) {
    fun voiceInterruptEnabled(): Boolean = voiceInterrupt != "off"

    fun sanitized(): ParentSettings {
        val pin = parentPin.filter { it.isDigit() }.padEnd(4, '0').take(4)
        val voiceSafe = if (voice in RealtimeProtocol.VOICES) voice else "coral"
        return copy(
            voice = voiceSafe,
            eyeColor = EyeColor.fromId(eyeColor).id,
            wakeSensitivity = wakeSensitivity.coerceIn(0f, 1f),
            silenceTimeoutSeconds = silenceTimeoutSeconds.coerceIn(6, 60),
            quietDimBrightness = quietDimBrightness.coerceIn(0.05f, 1f),
            quietMaxVolume = quietMaxVolume.coerceIn(0.05f, 1f),
            parentPin = pin,
            wakeEngine = "sherpa",
            realtimeModel = RealtimeProtocol.sanitizeModel(realtimeModel),
            voiceInterrupt = if (voiceInterrupt == "off") "off" else "on",
            turnPauseMs = RealtimeProtocol.sanitizeTurnPauseMs(turnPauseMs),
        )
    }

    fun quietConfig(): QuietHoursConfig = QuietHoursConfig(
        enabled = quietHoursEnabled,
        startMinuteOfDay = QuietHours.parseHhMm(quietHoursStart, 19 * 60 + 30),
        endMinuteOfDay = QuietHours.parseHhMm(quietHoursEnd, 7 * 60),
        dimBrightness = quietDimBrightness,
        maxVolumeFraction = quietMaxVolume,
    )
}

data class WatchStatus(
    val batteryPercent: Int,
    val charging: Boolean,
    val wifiIp: String,
    val bluetoothSpeaker: String,
    val faceState: String,
    val mood: String,
    val wakeEngine: String,
    val hasApiKey: Boolean,
    val settingsUrl: String,
    val quietHoursActive: Boolean,
    val configuredModel: String = "",
    val configuredVoice: String = "",
    val confirmedModel: String = "",
    val confirmedVoice: String = "",
    val voiceInterrupt: String = "on",
    val lastError: String = "",
    val sessionConfigured: Boolean = false,
)
