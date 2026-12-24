package com.blinkbot.wear.tools

import okhttp3.OkHttpClient
import okhttp3.Request

class PokemonClient(
    private val http: OkHttpClient = OkHttpClient(),
) {
    fun lookup(nameOrId: String): String {
        val query = PokemonParser.normalizeQuery(nameOrId)
        if (query.isBlank()) return "Please say a Pokémon name or number."
        val pokemonRaw = get("https://pokeapi.co/api/v2/pokemon/$query")
            ?: return "I could not find a Pokémon called $nameOrId."
        val facts = PokemonParser.parsePokemon(pokemonRaw)
        val speciesRaw = get("https://pokeapi.co/api/v2/pokemon-species/${facts.id}")
        val flavor = speciesRaw?.let { PokemonParser.parseSpeciesFlavor(it) }.orEmpty()
        return PokemonParser.summarize(facts.copy(pokedexEntry = flavor))
    }

    private fun get(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", "BlinkBot/1.0").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.string()
        }
    }
}
