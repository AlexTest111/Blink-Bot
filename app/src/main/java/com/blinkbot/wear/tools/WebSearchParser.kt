package com.blinkbot.wear.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object WebSearchParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun extractText(raw: String): String {
        val root = json.parseToJsonElement(raw).jsonObject
        root["output_text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { return it.trim() }

        val output = root["output"] as? JsonArray ?: return raw.take(1200)
        val chunks = mutableListOf<String>()
        output.forEach { itemEl ->
            val item = itemEl as? JsonObject ?: return@forEach
            if (item["type"]?.jsonPrimitive?.contentOrNull != "message") return@forEach
            val content = item["content"] as? JsonArray ?: return@forEach
            content.forEach { partEl ->
                val part = partEl as? JsonObject ?: return@forEach
                val text = part["text"]?.jsonPrimitive?.contentOrNull
                if (!text.isNullOrBlank()) chunks += text.trim()
            }
        }
        return chunks.joinToString("\n").ifBlank { "No kid-safe search result came back." }
    }

    fun requestBody(query: String, toolType: String = "web_search"): String {
        val safeQuery = query.replace("\\", "\\\\").replace("\"", "\\\"")
        return """
            {
              "model": "gpt-4o-mini",
              "tools": [{"type": "$toolType", "search_context_size": "low"}],
              "input": "You are helping a curious 6-year-old. Search the web and answer in 2-3 short, G-rated, factual sentences a child can understand. Skip scary, violent, or adult details. Query: $safeQuery"
            }
        """.trimIndent()
    }
}
