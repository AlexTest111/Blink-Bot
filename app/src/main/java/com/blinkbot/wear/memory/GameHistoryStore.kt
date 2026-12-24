package com.blinkbot.wear.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class GameItem(
    val game: String,
    val item: String,
    val loggedAtMs: Long,
)

class GameHistoryStore(
    private val file: File,
    private val maxPerGame: Int = 50,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun log(game: String, item: String): GameItem {
        val g = normalizeGame(game)
        val value = item.trim()
        require(value.isNotEmpty()) { "game item is required" }
        val all = loadAll().toMutableList()
        val entry = GameItem(g, value, clock())
        all += entry
        val trimmed = trimGame(all, g)
        persist(trimmed)
        return entry
    }

    @Synchronized
    fun recent(game: String, limit: Int = maxPerGame): List<GameItem> {
        val g = normalizeGame(game)
        return loadAll()
            .filter { it.game == g }
            .sortedByDescending { it.loggedAtMs }
            .take(limit.coerceAtLeast(0))
    }

    @Synchronized
    fun all(): List<GameItem> = loadAll().sortedByDescending { it.loggedAtMs }

    @Synchronized
    fun replaceAll(items: List<GameItem>) {
        persist(items)
    }

    @Synchronized
    fun clear(game: String? = null) {
        if (game.isNullOrBlank()) {
            persist(emptyList())
        } else {
            val g = normalizeGame(game)
            persist(loadAll().filterNot { it.game == g })
        }
    }

    private fun trimGame(items: List<GameItem>, game: String): List<GameItem> {
        val others = items.filterNot { it.game == game }
        val kept = items.filter { it.game == game }.sortedByDescending { it.loggedAtMs }.take(maxPerGame)
        return others + kept
    }

    private fun normalizeGame(game: String): String = game.trim().lowercase().ifEmpty { "general" }

    private fun loadAll(): List<GameItem> {
        if (!file.exists()) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        return json.decodeFromString(text)
    }

    private fun persist(items: List<GameItem>) {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(items))
    }
}
