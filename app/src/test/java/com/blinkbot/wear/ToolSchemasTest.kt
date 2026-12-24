package com.blinkbot.wear

import com.blinkbot.wear.tools.ToolSchemas
import com.blinkbot.wear.tools.WebSearchParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolSchemasTest {
    @Test
    fun everyToolKeepsRequiredBesideProperties() {
        val tools = ToolSchemas.definitions()
        assertTrue(tools.isNotEmpty())
        tools.forEach { element ->
            val tool = element.jsonObject
            assertTrue(tool["type"]?.jsonPrimitive?.content == "function")
            assertTrue(tool["name"]?.jsonPrimitive?.content?.isNotBlank() == true)
            val parameters = tool["parameters"]!!.jsonObject
            val properties = parameters["properties"]!!.jsonObject
            properties.forEach { (name, schema) ->
                assertFalse("properties.$name must not be the required array", name == "required")
                val schemaObject = schema as? JsonObject
                assertTrue("parameters.properties.$name must be a schema object", schemaObject != null)
                assertTrue(schemaObject!!["type"] is JsonPrimitive)
                assertFalse(schemaObject.containsKey("required"))
            }
            val required = parameters["required"]
            if (required != null) {
                assertTrue(required is JsonArray)
                required.jsonArray.forEach { field ->
                    val key = field.jsonPrimitive.content
                    assertTrue("required field $key missing from properties", properties.containsKey(key))
                }
            }
        }
        assertTrue(WebSearchParser.requestBody("Bluey").contains("\"type\": \"web_search\""))
        assertTrue(WebSearchParser.requestBody("Bluey", "web_search_preview").contains("web_search_preview"))
        assertTrue(WebSearchParser.requestBody("Bluey").contains("\"model\": \"gpt-4o-mini\""))
    }
}
