package com.blinkbot.wear.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PokemonFacts(
    val id: Int,
    val name: String,
    val types: List<String>,
    val heightMeters: Double,
    val weightKg: Double,
    val stats: Map<String, Int>,
    val pokedexEntry: String,
)

object PokemonParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parsePokemon(raw: String): PokemonFacts {
        val obj = json.parseToJsonElement(raw).jsonObject
        val id = obj["id"]?.jsonPrimitive?.intOrNull ?: 0
        val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val height = (obj["height"]?.jsonPrimitive?.intOrNull ?: 0) / 10.0
        val weight = (obj["weight"]?.jsonPrimitive?.intOrNull ?: 0) / 10.0
        val types = obj["types"]?.jsonArray?.mapNotNull { element ->
            element.jsonObject["type"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
        }.orEmpty()
        val stats = obj["stats"]?.jsonArray?.mapNotNull { element ->
            val statObj = element.jsonObject
            val statName = statObj["stat"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val value = statObj["base_stat"]?.jsonPrimitive?.intOrNull ?: 0
            statName to value
        }?.toMap().orEmpty()
        return PokemonFacts(
            id = id,
            name = name,
            types = types,
            heightMeters = height,
            weightKg = weight,
            stats = stats,
            pokedexEntry = "",
        )
    }

    fun parseSpeciesFlavor(raw: String): String {
        val obj = json.parseToJsonElement(raw).jsonObject
        val entries = obj["flavor_text_entries"] as? JsonArray ?: return ""
        val english = entries.mapNotNull { it as? JsonObject }.firstOrNull { entry ->
            entry["language"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull == "en"
        } ?: return ""
        return english["flavor_text"]?.jsonPrimitive?.contentOrNull
            ?.replace('\n', ' ')
            ?.replace('\u000c', ' ')
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
    }

    fun summarize(facts: PokemonFacts): String {
        val types = facts.types.joinToString(" and ").ifBlank { "unknown" }
        val stats = facts.stats.entries.joinToString(", ") { "${it.key} ${it.value}" }
        val entry = facts.pokedexEntry.ifBlank { "No Pokédex entry found." }
        return buildString {
            append(facts.name.replaceFirstChar { it.uppercase() })
            append(" is Pokédex #${facts.id}. ")
            append("Type: $types. ")
            append("Height ${facts.heightMeters} m, weight ${facts.weightKg} kg. ")
            if (stats.isNotBlank()) append("Base stats: $stats. ")
            append(entry)
        }
    }

    fun normalizeQuery(nameOrId: String): String {
        return nameOrId.trim().lowercase().replace(" ", "-")
    }
}
