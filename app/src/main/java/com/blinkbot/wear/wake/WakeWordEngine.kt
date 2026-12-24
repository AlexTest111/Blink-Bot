package com.blinkbot.wear.wake

interface WakeWordEngine {
    val name: String
    fun preload()
    fun start(onWake: () -> Unit)
    fun pause()
    fun shutdown()
    fun isAvailable(): Boolean
    fun status(): String = name
}
