package com.blinkbot.wear.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsRepository(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val prefs: SharedPreferences =
        context.getSharedPreferences("blink_bot_settings", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "blink_bot_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    @Synchronized
    fun load(): ParentSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return ParentSettings()
        return runCatching { json.decodeFromString<ParentSettings>(raw).sanitized() }
            .getOrDefault(ParentSettings())
    }

    @Synchronized
    fun save(settings: ParentSettings) {
        prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings.sanitized())).apply()
    }

    @Synchronized
    fun apiKey(): String = secure.getString(KEY_API, "").orEmpty()

    @Synchronized
    fun setApiKey(key: String) {
        secure.edit().putString(KEY_API, key.trim()).apply()
    }

    companion object {
        private const val KEY_SETTINGS = "parent_settings"
        private const val KEY_API = "openai_api_key"
    }
}
