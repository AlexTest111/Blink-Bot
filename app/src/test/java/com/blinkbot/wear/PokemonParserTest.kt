package com.blinkbot.wear

import com.blinkbot.wear.tools.PokemonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PokemonParserTest {
    @Test
    fun parsesPokemonAndSpeciesFlavor() {
        val pokemon = """
            {
              "id": 25,
              "name": "pikachu",
              "height": 4,
              "weight": 60,
              "types": [{"slot":1,"type":{"name":"electric"}}],
              "stats": [
                {"base_stat":35,"stat":{"name":"hp"}},
                {"base_stat":55,"stat":{"name":"attack"}}
              ]
            }
        """.trimIndent()
        val species = """
            {
              "flavor_text_entries": [
                {"flavor_text":"When it is angered,\nit discharges energy.","language":{"name":"en"}},
                {"flavor_text":"ignored","language":{"name":"ja"}}
              ]
            }
        """.trimIndent()

        val facts = PokemonParser.parsePokemon(pokemon)
        val flavor = PokemonParser.parseSpeciesFlavor(species)
        assertEquals(25, facts.id)
        assertEquals("pikachu", facts.name)
        assertEquals(listOf("electric"), facts.types)
        assertEquals(0.4, facts.heightMeters, 0.001)
        assertEquals(6.0, facts.weightKg, 0.001)
        assertEquals(35, facts.stats["hp"])
        assertTrue(flavor.contains("discharges energy"))
        val summary = PokemonParser.summarize(facts.copy(pokedexEntry = flavor))
        assertTrue(summary.contains("Pikachu"))
        assertTrue(summary.contains("electric"))
    }
}
