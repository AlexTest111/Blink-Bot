package com.blinkbot.wear.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class MemoryEntry(
    val category: String,
    val key: String,
    val value: String,
    val updatedAtMs: Long,
)

class MemoryStore(
    private val file: File,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun save(category: String, key: String, value: String): MemoryEntry {
        val cat = category.trim().ifEmpty { "general" }
        val k = key.trim()
        require(k.isNotEmpty()) { "memory key is required" }
        val entries = loadAll().toMutableList()
        val index = entries.indexOfFirst { it.category.equals(cat, true) && it.key.equals(k, true) }
        val entry = MemoryEntry(cat, k, value.trim(), clock())
        if (index >= 0) entries[index] = entry else entries += entry
        persist(entries)
        return entry
    }

    @Synchronized
    fun getMemories(): List<MemoryEntry> = loadAll().sortedWith(compareBy({ it.category.lowercase() }, { it.key.lowercase() }))

    @Synchronized
    fun replaceAll(entries: List<MemoryEntry>) {
        persist(entries.map { it.copy(category = it.category.trim(), key = it.key.trim(), value = it.value.trim()) })
    }

    @Synchronized
    fun clear() {
        persist(emptyList())
    }

    fun asPromptBlock(): String {
        val entries = getMemories()
        if (entries.isEmpty()) return "No saved memories yet."
        return entries.joinToString("\n") { "- [${it.category}] ${it.key}: ${it.value}" }
    }

    private fun loadAll(): List<MemoryEntry> {
        if (!file.exists()) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        return json.decodeFromString(text)
    }

    private fun persist(entries: List<MemoryEntry>) {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(entries))
    }
}
