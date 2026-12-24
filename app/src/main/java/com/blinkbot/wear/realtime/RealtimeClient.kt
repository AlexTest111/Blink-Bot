package com.blinkbot.wear.realtime

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

class RealtimeClient(
    private val listener: Listener,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
) {
    interface Listener {
        fun onOpen()
        fun onEvent(event: RealtimeServerEvent)
        fun onClosed(reason: String)
    }

    @Volatile private var socket: WebSocket? = null

    fun connect(apiKey: String, model: String = RealtimeProtocol.MODEL, voice: String = "coral") {
        close()
        val safeModel = RealtimeProtocol.sanitizeModel(model)
        val request = Request.Builder()
            .url(RealtimeProtocol.websocketUrl(safeModel))
            .header("Authorization", "Bearer $apiKey")
            .header("OpenAI-Safety-Identifier", "blink-bot-kid-watch")
            .apply {
                if (RealtimeProtocol.isLegacyBetaModel(safeModel)) {
                    header("OpenAI-Beta", "realtime=v1")
                }
            }
            .build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "connecting model=$safeModel voice=$voice")
                listener.onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = runCatching { RealtimeProtocol.parse(text) }
                    .getOrElse { RealtimeServerEvent.Error(it.message ?: "parse error") }
                listener.onEvent(event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "websocket closed code=$code reason=$reason")
                listener.onClosed(reason.ifBlank { "closed code=$code" })
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val status = response?.code
                val body = runCatching { response?.body?.string() }.getOrNull().orEmpty()
                Log.i(TAG, "websocket failure status=$status body=$body error=${t.message}")
                val detail = buildString {
                    append(t.message ?: "websocket failure")
                    if (status != null) append(" status=").append(status)
                    if (body.isNotBlank()) append(" body=").append(body.take(240))
                }
                listener.onClosed(detail)
            }
        })
    }

    fun send(text: String) {
        socket?.send(text)
    }

    fun close() {
        socket?.close(1000, "bye")
        socket = null
    }

    fun isOpen(): Boolean = socket != null

    companion object {
        private const val TAG = "BlinkBotRealtime"
    }
}
