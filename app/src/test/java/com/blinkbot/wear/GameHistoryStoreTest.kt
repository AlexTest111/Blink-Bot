package com.blinkbot.wear

import com.blinkbot.wear.memory.GameHistoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameHistoryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun rollingLogKeepsLatestFiftyItemsPerGame() {
        var now = 0L
        val store = GameHistoryStore(folder.newFile("games.json"), maxPerGame = 50) { ++now }
        repeat(60) { index -> store.log("pokemon trivia", "mon-$index") }
        store.log("animal trivia", "otter")

        val recent = store.recent("pokemon trivia")
        assertEquals(50, recent.size)
        assertEquals("mon-59", recent.first().item)
        assertEquals("mon-10", recent.last().item)
        assertFalse(recent.any { it.item == "mon-0" })
        assertEquals(1, store.recent("animal trivia").size)
    }
}
