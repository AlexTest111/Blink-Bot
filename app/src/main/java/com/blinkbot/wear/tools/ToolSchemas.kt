package com.blinkbot.wear.tools

import com.blinkbot.wear.face.Mood
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object ToolSchemas {
    fun definitions(): JsonArray = buildJsonArray {
        add(
            function(
                "set_expression",
                "Change Nova's eyes to match the current mood. Use happy or excited when Nova says she is feeling great or happy. Do not use curious for a cheerful answer.",
                required = listOf("mood"),
            ) {
                putJsonObject("mood") {
                    put("type", "string")
                    put("description", "One of: ${Mood.toolMoods.joinToString()}")
                    putJsonArray("enum") { Mood.toolMoods.forEach { add(JsonPrimitive(it)) } }
                }
            },
        )
        add(
            function(
                "save_memory",
                "Save a kid-safe fact such as a nickname, favorite dinosaur, Pokémon, animal, or story recap.",
                required = listOf("category", "key", "value"),
            ) {
                putJsonObject("category") { put("type", "string") }
                putJsonObject("key") { put("type", "string") }
                putJsonObject("value") { put("type", "string") }
            },
        )
        add(function("get_memories", "Read every saved local memory.") {})
        add(
            function(
                "log_game_item",
                "Remember a trivia or game item so it is not repeated soon.",
                required = listOf("game", "item"),
            ) {
                putJsonObject("game") { put("type", "string") }
                putJsonObject("item") { put("type", "string") }
            },
        )
        add(
            function(
                "get_recent_game_items",
                "List recently used items for a game.",
                required = listOf("game"),
            ) {
                putJsonObject("game") { put("type", "string") }
            },
        )
        add(
            function(
                "lookup_pokemon",
                "Look up accurate Pokémon facts from PokéAPI by name or Pokédex number.",
                required = listOf("name_or_id"),
            ) {
                putJsonObject("name_or_id") { put("type", "string") }
            },
        )
        add(
            function(
                "web_search",
                "Kid-safe live web lookup for fresh facts a 4-to-6-year-old asked about.",
                required = listOf("query"),
            ) {
                putJsonObject("query") { put("type", "string") }
            },
        )
        add(
            function(
                "start_timer",
                "Start a fun countdown timer such as toothbrushing or cleanup.",
                required = listOf("label", "seconds"),
            ) {
                putJsonObject("label") { put("type", "string") }
                putJsonObject("seconds") { put("type", "integer") }
            },
        )
    }

    private fun function(
        name: String,
        description: String,
        required: List<String> = emptyList(),
        properties: JsonObjectBuilder.() -> Unit,
    ) = buildJsonObject {
        put("type", "function")
        put("name", name)
        put("description", description)
        put(
            "parameters",
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties", properties)
                if (required.isNotEmpty()) {
                    put(
                        "required",
                        buildJsonArray { required.forEach { add(JsonPrimitive(it)) } },
                    )
                }
            },
        )
    }
}
