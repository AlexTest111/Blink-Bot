package com.blinkbot.wear.tools

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class WebSearchClient(
    private val apiKey: () -> String,
    private val http: OkHttpClient = OkHttpClient(),
) {
    fun search(query: String): String {
        val key = apiKey()
        if (key.isBlank()) return "A grown-up still needs to add the OpenAI key."
        val current = post(key, WebSearchParser.requestBody(query, "web_search"), "web_search")
        if (current != null) return WebSearchParser.extractText(current)
        val preview = post(key, WebSearchParser.requestBody(query, "web_search_preview"), "web_search_preview")
        return preview?.let { WebSearchParser.extractText(it) } ?: "I could not search the web just now."
    }

    private fun post(key: String, body: String, toolType: String): String? {
        val request = Request.Builder()
            .url("https://api.openai.com/v1/responses")
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    Log.i(TAG, "web_search $toolType status=${response.code}")
                    text
                } else {
                    Log.i(TAG, "web_search $toolType failed status=${response.code} body=${text.take(240)}")
                    null
                }
            }
        } catch (error: Exception) {
            Log.i(TAG, "web_search $toolType error=${error.message}")
            null
        }
    }

    companion object {
        private const val TAG = "BlinkBotTools"
    }
}
