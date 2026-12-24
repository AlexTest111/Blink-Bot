package com.blinkbot.wear.tools

import android.util.Log
import com.blinkbot.wear.face.Mood
import com.blinkbot.wear.memory.GameHistoryStore
import com.blinkbot.wear.memory.MemoryStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ToolExecutor(
    private val memoryStore: MemoryStore,
    private val gameHistory: GameHistoryStore,
    private val pokemonClient: PokemonClient,
    private val webSearchClient: WebSearchClient,
    private val onExpression: (Mood) -> Unit,
    private val onTimer: (label: String, seconds: Int) -> Unit,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun execute(name: String, argumentsJson: String): String {
        Log.i(TAG, "tool call: $name args=$argumentsJson")
        val args = runCatching { json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
        return try {
            when (name) {
                "set_expression" -> {
                    val mood = Mood.fromId(args?.get("mood")?.jsonPrimitive?.contentOrNull)
                    onExpression(mood)
                    """{"ok":true,"mood":"${mood.id}"}"""
                }
                "save_memory" -> {
                    val category = args?.get("category")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val key = args?.get("key")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val value = args?.get("value")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val saved = memoryStore.save(category, key, value)
                    """{"ok":true,"category":"${saved.category}","key":"${saved.key}"}"""
                }
                "get_memories" -> {
                    val block = memoryStore.asPromptBlock().replace("\"", "'")
                    """{"memories":"$block"}"""
                }
                "log_game_item" -> {
                    val game = args?.get("game")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val item = args?.get("item")?.jsonPrimitive?.contentOrNull.orEmpty()
                    gameHistory.log(game, item)
                    """{"ok":true}"""
                }
                "get_recent_game_items" -> {
                    val game = args?.get("game")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val items = gameHistory.recent(game).joinToString(",") { "\"${it.item.replace("\"", "'")}\"" }
                    """{"game":"$game","items":[$items]}"""
                }
                "lookup_pokemon" -> {
                    val query = args?.get("name_or_id")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val summary = pokemonClient.lookup(query).replace("\"", "'")
                    """{"result":"$summary"}"""
                }
                "web_search" -> {
                    val query = args?.get("query")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val summary = webSearchClient.search(query).replace("\"", "'")
                    """{"result":"$summary"}"""
                }
                "start_timer" -> {
                    val label = args?.get("label")?.jsonPrimitive?.contentOrNull ?: "Timer"
                    val seconds = args?.get("seconds")?.jsonPrimitive?.intOrNull ?: 60
                    onTimer(label, seconds.coerceIn(5, 15 * 60))
                    """{"ok":true,"label":"$label","seconds":$seconds}"""
                }
                else -> """{"error":"unknown tool"}"""
            }
        } catch (t: Throwable) {
            Log.i(TAG, "tool call failed: $name error=${t.message}")
            """{"error":"${t.message?.replace("\"", "'")}"}"""
        }
    }

    companion object {
        private const val TAG = "BlinkBotTools"
    }
}
