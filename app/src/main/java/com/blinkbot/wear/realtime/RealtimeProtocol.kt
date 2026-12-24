package com.blinkbot.wear.realtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64

object RealtimeProtocol {
    const val MODEL = "gpt-realtime-2.1-mini"
    const val SAMPLE_RATE = 24_000
    const val DEFAULT_TURN_PAUSE_MS = 1500
    const val MIN_TURN_PAUSE_MS = 700
    const val MAX_TURN_PAUSE_MS = 3000
    const val PREFIX_PADDING_MS = 400
    const val VAD_THRESHOLD = 0.55
    val VOICES = listOf("coral", "verse", "sage", "shimmer", "ballad", "ash", "alloy", "echo", "marin", "cedar")
    val MODELS = listOf(
        "gpt-realtime-2.1-mini",
        "gpt-realtime-2.1",
        "gpt-realtime",
        "gpt-realtime-mini",
        "gpt-4o-realtime-preview",
        "gpt-4o-mini-realtime-preview",
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val modelId = Regex("[A-Za-z0-9._-]{1,80}")

    fun sanitizeModel(raw: String?): String {
        val cleaned = raw?.trim().orEmpty()
        return if (modelId.matches(cleaned)) cleaned else MODEL
    }

    fun websocketUrl(model: String = MODEL): String {
        val safe = sanitizeModel(model)
        return "wss://api.openai.com/v1/realtime?model=$safe"
    }

    fun isLegacyBetaModel(model: String): Boolean {
        return sanitizeModel(model).startsWith("gpt-4o-")
    }

    fun sanitizeTurnPauseMs(raw: Int): Int = raw.coerceIn(MIN_TURN_PAUSE_MS, MAX_TURN_PAUSE_MS)

    fun sessionUpdate(
        instructions: String,
        voice: String,
        toolsJson: JsonArray,
        model: String = MODEL,
        turnPauseMs: Int = DEFAULT_TURN_PAUSE_MS,
        includeVoice: Boolean = true,
    ): String {
        val safeVoice = if (voice in VOICES) voice else "coral"
        val safeModel = sanitizeModel(model)
        val pauseMs = sanitizeTurnPauseMs(turnPauseMs)
        val payload = buildJsonObject {
            put("type", "session.update")
            put(
                "session",
                if (isLegacyBetaModel(safeModel)) {
                    legacyBetaSession(instructions, safeVoice, toolsJson, pauseMs, includeVoice)
                } else {
                    gaSession(instructions, safeVoice, toolsJson, pauseMs, includeVoice)
                },
            )
        }
        return payload.toString()
    }

    private fun gaSession(
        instructions: String,
        voice: String,
        toolsJson: JsonArray,
        turnPauseMs: Int,
        includeVoice: Boolean,
    ) = buildJsonObject {
        put("type", "realtime")
        put("output_modalities", buildJsonArray { add(JsonPrimitive("audio")) })
        put("instructions", instructions)
        put("tools", toolsJson)
        put("tool_choice", "auto")
        put(
            "audio",
            buildJsonObject {
                put(
                    "input",
                    buildJsonObject {
                        put(
                            "format",
                            buildJsonObject {
                                put("type", "audio/pcm")
                                put("rate", SAMPLE_RATE)
                            },
                        )
                        put("turn_detection", turnDetection(turnPauseMs))
                    },
                )
                put(
                    "output",
                    buildJsonObject {
                        put(
                            "format",
                            buildJsonObject {
                                put("type", "audio/pcm")
                                put("rate", SAMPLE_RATE)
                            },
                        )
                        if (includeVoice) put("voice", voice)
                    },
                )
            },
        )
    }

    private fun legacyBetaSession(
        instructions: String,
        voice: String,
        toolsJson: JsonArray,
        turnPauseMs: Int,
        includeVoice: Boolean,
    ) = buildJsonObject {
        put(
            "modalities",
            buildJsonArray {
                add(JsonPrimitive("audio"))
                add(JsonPrimitive("text"))
            },
        )
        if (includeVoice) put("voice", voice)
        put("instructions", instructions)
        put("tools", toolsJson)
        put("tool_choice", "auto")
        put("input_audio_format", "pcm16")
        put("output_audio_format", "pcm16")
        put("turn_detection", turnDetection(turnPauseMs))
    }

    private fun turnDetection(turnPauseMs: Int) = buildJsonObject {
        put("type", "server_vad")
        put("threshold", VAD_THRESHOLD)
        put("prefix_padding_ms", PREFIX_PADDING_MS)
        put("silence_duration_ms", turnPauseMs)
        // Local barge-in is the only interrupt. Server auto-interrupt treats
        // speaker echo as the child talking and cancels the reply.
        put("interrupt_response", false)
        put("create_response", true)
    }

    fun appendAudio(pcm16le: ByteArray, length: Int = pcm16le.size): String {
        val count = length.coerceIn(0, pcm16le.size)
        val slice = if (count == pcm16le.size) pcm16le else pcm16le.copyOf(count)
        val encoded = Base64.getEncoder().encodeToString(slice)
        return buildJsonObject {
            put("type", "input_audio_buffer.append")
            put("audio", encoded)
        }.toString()
    }

    fun truncate(itemId: String, audioEndMs: Int, contentIndex: Int = 0): String {
        return buildJsonObject {
            put("type", "conversation.item.truncate")
            put("item_id", itemId)
            put("content_index", contentIndex)
            put("audio_end_ms", audioEndMs.coerceAtLeast(0))
        }.toString()
    }

    fun pcmDurationMs(byteCount: Int, sampleRate: Int = SAMPLE_RATE): Int {
        if (byteCount <= 0 || sampleRate <= 0) return 0
        return ((byteCount / 2) * 1000L / sampleRate).toInt()
    }

    /** Clamp truncate to the audio OpenAI actually has for this item. */
    fun truncateEndMs(playedMs: Int, receivedAudioMs: Int): Int? {
        if (playedMs <= 0 || receivedAudioMs <= 0) return null
        return minOf(playedMs, receivedAudioMs)
    }

    fun cancelResponse(): String = """{"type":"response.cancel"}"""

    fun clearInputAudioBuffer(): String = """{"type":"input_audio_buffer.clear"}"""

    fun createResponse(): String = """{"type":"response.create"}"""

    fun functionOutput(callId: String, output: String): String {
        return buildJsonObject {
            put("type", "conversation.item.create")
            put(
                "item",
                buildJsonObject {
                    put("type", "function_call_output")
                    put("call_id", callId)
                    put("output", output)
                },
            )
        }.toString()
    }

    fun parse(raw: String): RealtimeServerEvent {
        val obj = json.parseToJsonElement(raw).jsonObject
        val type = obj.string("type").orEmpty()
        return when (type) {
            "session.created" -> sessionEvent(obj, created = true)
            "session.updated" -> sessionEvent(obj, created = false)
            "input_audio_buffer.speech_started" -> RealtimeServerEvent.SpeechStarted
            "input_audio_buffer.speech_stopped" -> RealtimeServerEvent.SpeechStopped
            "response.created" -> RealtimeServerEvent.ResponseCreated
            "response.output_audio.delta", "response.audio.delta" -> {
                val delta = obj.string("delta").orEmpty()
                val itemId = obj.string("item_id")
                RealtimeServerEvent.AudioDelta(itemId, decodeAudio(delta))
            }
            "response.output_audio.done", "response.audio.done" -> RealtimeServerEvent.AudioDone(obj.string("item_id"))
            "response.output_audio_transcript.delta", "response.audio_transcript.delta" ->
                RealtimeServerEvent.TranscriptDelta(obj.string("delta").orEmpty())
            "response.function_call_arguments.done" -> RealtimeServerEvent.FunctionCall(
                callId = obj.string("call_id").orEmpty(),
                name = obj.string("name").orEmpty(),
                arguments = obj.string("arguments").orEmpty(),
            )
            "response.done" -> parseResponseDone(obj)
            "error" -> RealtimeServerEvent.Error(obj.obj("error")?.string("message") ?: obj.string("message") ?: "realtime error")
            else -> RealtimeServerEvent.Other(type)
        }
    }

    fun decodeAudio(base64: String): ByteArray {
        if (base64.isBlank()) return ByteArray(0)
        return Base64.getDecoder().decode(base64)
    }

    private fun parseResponseDone(obj: JsonObject): RealtimeServerEvent {
        val response = obj.obj("response")
        val status = response?.string("status")
        val calls = mutableListOf<RealtimeServerEvent.FunctionCall>()
        val output = response?.get("output") as? JsonArray
        output?.forEach { element ->
            val item = element as? JsonObject ?: return@forEach
            if (item.string("type") == "function_call") {
                calls += RealtimeServerEvent.FunctionCall(
                    callId = item.string("call_id").orEmpty(),
                    name = item.string("name").orEmpty(),
                    arguments = item.string("arguments").orEmpty(),
                )
            }
        }
        return RealtimeServerEvent.ResponseDone(status = status, functionCalls = calls)
    }

    private fun sessionEvent(obj: JsonObject, created: Boolean): RealtimeServerEvent {
        val session = obj.obj("session")
        val model = session?.string("model")
        val voice = session?.string("voice")
            ?: session?.obj("audio")?.obj("output")?.string("voice")
            ?: session?.obj("audio")?.obj("output")?.obj("voice")?.string("id")
        return if (created) {
            RealtimeServerEvent.SessionCreated(session?.string("id"), model, voice)
        } else {
            RealtimeServerEvent.SessionUpdated(model, voice)
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
}

sealed class RealtimeServerEvent {
    data class SessionCreated(
        val sessionId: String?,
        val model: String? = null,
        val voice: String? = null,
    ) : RealtimeServerEvent()
    data class SessionUpdated(
        val model: String? = null,
        val voice: String? = null,
    ) : RealtimeServerEvent()
    data object SpeechStarted : RealtimeServerEvent()
    data object SpeechStopped : RealtimeServerEvent()
    data object ResponseCreated : RealtimeServerEvent()
    data class AudioDelta(val itemId: String?, val pcm: ByteArray) : RealtimeServerEvent()
    data class AudioDone(val itemId: String?) : RealtimeServerEvent()
    data class TranscriptDelta(val text: String) : RealtimeServerEvent()
    data class FunctionCall(val callId: String, val name: String, val arguments: String) : RealtimeServerEvent()
    data class ResponseDone(val status: String?, val functionCalls: List<FunctionCall>) : RealtimeServerEvent()
    data class Error(val message: String) : RealtimeServerEvent()
    data class Other(val type: String) : RealtimeServerEvent()
}
