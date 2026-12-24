package com.blinkbot.wear.wake

import android.content.Context
import android.util.Log
import com.blinkbot.wear.settings.ParentSettings

object WakeWordEngineFactory {
    private const val TAG = "BlinkBotWake"

    fun create(context: Context, settings: () -> ParentSettings): WakeWordEngine {
        val engine = SherpaWakeWordEngine(context.applicationContext) { settings().wakeSensitivity }
        Log.i(TAG, "selected engine=${engine.name} available=${engine.isAvailable()} requested=${settings().wakeEngine}")
        return engine
    }
}
