package com.blinkbot.wear.audio

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

object PcmMath {
    fun rmsLevel(pcm16le: ByteArray, length: Int = pcm16le.size): Float {
        val limit = length.coerceIn(0, pcm16le.size)
        if (limit < 2) return 0f
        var sum = 0.0
        var count = 0
        var i = 0
        while (i + 1 < limit) {
            val sample = (pcm16le[i].toInt() and 0xff) or (pcm16le[i + 1].toInt() shl 8)
            val signed = sample.toShort().toInt()
            sum += signed.toDouble() * signed.toDouble()
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sum / count) / 32768.0
        return rms.toFloat().coerceIn(0f, 1f)
    }

    fun peakLevel(pcm16le: ByteArray): Float {
        var peak = 0
        var i = 0
        while (i + 1 < pcm16le.size) {
            val sample = (pcm16le[i].toInt() and 0xff) or (pcm16le[i + 1].toInt() shl 8)
            peak = maxOf(peak, abs(sample.toShort().toInt()))
            i += 2
        }
        return (peak / 32768f).coerceIn(0f, 1f)
    }

    fun downsample24kTo16k(input: ShortArray): ShortArray {
        if (input.isEmpty()) return shortArrayOf()
        val outLen = (input.size * 2) / 3
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val src = i * 3 / 2
            out[i] = input[min(src, input.lastIndex)]
        }
        return out
    }

    fun bytesToShorts(pcm16le: ByteArray): ShortArray {
        val out = ShortArray(pcm16le.size / 2)
        var i = 0
        var o = 0
        while (i + 1 < pcm16le.size) {
            val sample = (pcm16le[i].toInt() and 0xff) or (pcm16le[i + 1].toInt() shl 8)
            out[o++] = sample.toShort()
            i += 2
        }
        return out
    }
}
