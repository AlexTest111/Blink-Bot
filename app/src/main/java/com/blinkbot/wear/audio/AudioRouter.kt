package com.blinkbot.wear.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack

object AudioRouter {
    fun builtinMic(context: Context): AudioDeviceInfo? {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return manager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    fun lockRecordToWatchMic(context: Context, recorder: AudioRecord) {
        builtinMic(context)?.let { recorder.setPreferredDevice(it) }
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // Stay in normal media mode so a paired Bluetooth speaker uses A2DP, not HFP/SCO.
        manager.mode = AudioManager.MODE_NORMAL
        @Suppress("DEPRECATION")
        manager.isBluetoothScoOn = false
        manager.stopBluetoothSco()
    }

    fun preferMediaOutput(track: AudioTrack, context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val a2dp = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        if (a2dp != null) {
            track.setPreferredDevice(a2dp)
        }
    }

    fun bluetoothA2dpActive(context: Context): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
    }

    fun bluetoothSpeakerLabel(context: Context): String {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        return device?.productName?.toString()?.ifBlank { "Bluetooth A2DP speaker" } ?: "Watch speaker"
    }
}
