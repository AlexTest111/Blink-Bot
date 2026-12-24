package com.blinkbot.wear

import com.blinkbot.wear.memory.MemoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun saveAndReloadMemories() {
        val file = folder.newFile("memories.json")
        val store = MemoryStore(file) { 10L }
        store.save("favorites", "dinosaur", "T-Rex")
        store.save("favorites", "pokemon", "Eevee")
        store.save("favorites", "dinosaur", "Triceratops")

        val reloaded = MemoryStore(file)
        val memories = reloaded.getMemories()
        assertEquals(2, memories.size)
        assertEquals("Triceratops", memories.first { it.key == "dinosaur" }.value)
        assertTrue(reloaded.asPromptBlock().contains("Eevee"))
    }

    @Test
    fun clearRemovesEverything() {
        val store = MemoryStore(folder.newFile("m.json"))
        store.save("nicknames", "hero", "Captain Nova")
        store.clear()
        assertTrue(store.getMemories().isEmpty())
    }
}
