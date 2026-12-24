package com.blinkbot.wear.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import com.blinkbot.wear.BlinkBotApp
import com.blinkbot.wear.MainActivity
import com.blinkbot.wear.R
import com.blinkbot.wear.audio.AudioRouter
import com.blinkbot.wear.audio.MicCapture
import com.blinkbot.wear.audio.MicUplinkGate
import com.blinkbot.wear.audio.PcmMath
import com.blinkbot.wear.audio.PcmPlayer
import com.blinkbot.wear.face.EyeColor
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.FaceUiState
import com.blinkbot.wear.face.Mood
import com.blinkbot.wear.face.ReplyExpression
import com.blinkbot.wear.face.TimerUi
import com.blinkbot.wear.memory.GameHistoryStore
import com.blinkbot.wear.memory.MemoryStore
import com.blinkbot.wear.realtime.KidPrompt
import com.blinkbot.wear.realtime.RealtimeClient
import com.blinkbot.wear.realtime.RealtimeProtocol
import com.blinkbot.wear.realtime.RealtimeServerEvent
import com.blinkbot.wear.realtime.SessionConfig
import com.blinkbot.wear.realtime.SilenceTimeout
import com.blinkbot.wear.server.ParentBackend
import com.blinkbot.wear.server.ParentSettingsServer
import com.blinkbot.wear.server.SettingsApi
import com.blinkbot.wear.settings.ParentSettings
import com.blinkbot.wear.settings.QuietHours
import com.blinkbot.wear.settings.SettingsRepository
import com.blinkbot.wear.settings.WatchStatus
import com.blinkbot.wear.tools.PokemonClient
import com.blinkbot.wear.tools.ToolExecutor
import com.blinkbot.wear.tools.ToolSchemas
import com.blinkbot.wear.tools.WebSearchClient
import com.blinkbot.wear.wake.WakeWordEngine
import com.blinkbot.wear.wake.WakeWordEngineFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

class BlinkBotService : Service(), ParentBackend {
    inner class LocalBinder : Binder() {
        fun service(): BlinkBotService = this@BlinkBotService
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val wakeControl = Executors.newSingleThreadExecutor { worker ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            worker.run()
        }, "blink-wake-control").apply { isDaemon = true }
    }
    private val ui = MutableStateFlow(FaceUiState())
    val faceState: StateFlow<FaceUiState> = ui

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var memoryStore: MemoryStore
    private lateinit var gameHistory: GameHistoryStore
    private lateinit var player: PcmPlayer
    private lateinit var tools: ToolExecutor
    private var server: ParentSettingsServer? = null
    private var wakeEngine: WakeWordEngine? = null
    private var mic: MicCapture? = null
    private var realtime: RealtimeClient? = null
    private var silence = SilenceTimeout()
    private val uplink = MicUplinkGate(cooldownMs = 500L)
    private var wakeLock: PowerManager.WakeLock? = null
    private var loops: Job? = null
    private val sessionOpen = AtomicBoolean(false)
    private val uiVisible = AtomicBoolean(false)
    private val handledCalls = mutableSetOf<String>()
    private var currentItemId: String? = null
    private var receivedAudioMs = 0
    private var bedtimeMode = false
    private val replyTranscript = StringBuilder()
    private var timerJob: Job? = null
    @Volatile private var lastSettings = ParentSettings()
    @Volatile private var confirmedModel = ""
    @Volatile private var confirmedVoice = ""
    @Volatile private var activeSessionModel: String? = null
    @Volatile private var activeSessionVoice: String? = null
    @Volatile private var activeTurnPauseMs: Int? = null
    @Volatile private var lastError = ""
    @Volatile private var sessionConfigError = ""
    @Volatile private var sessionUpdatedConfirmed = false
    @Volatile private var activeResponseInFlight = false
    @Volatile private var lastBargeLogMs = 0L

    override fun onCreate() {
        super.onCreate()
        settingsRepo = SettingsRepository(this)
        lastSettings = settingsRepo.load()
        memoryStore = MemoryStore(File(filesDir, "memories.json"))
        gameHistory = GameHistoryStore(File(filesDir, "game_history.json"))
        player = PcmPlayer(
            context = this,
            onLevel = { level -> ui.value = ui.value.copy(outputLevel = level) },
            onPlaybackStarted = {
                if (sessionOpen.get()) uplink.onHardwarePlaybackStarted()
            },
            onHeadFinished = {
                if (sessionOpen.get()) {
                    uplink.onPlaybackHeadFinished(System.currentTimeMillis())
                    dispatchUplink(null)
                }
            },
        )
        tools = ToolExecutor(
            memoryStore = memoryStore,
            gameHistory = gameHistory,
            pokemonClient = PokemonClient(),
            webSearchClient = WebSearchClient(apiKey = { settingsRepo.apiKey() }),
            onExpression = { mood -> setMood(mood) },
            onTimer = { label, seconds -> startTimer(label, seconds) },
        )
        startInForeground()
        acquireWakeLock()
        player.start()
        startParentServer()
        applySettings(lastSettings)
        startHousekeeping()
        onWakeControl {
            ensureWakeEngine().preload()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        uiVisible.set(false)
        sessionOpen.set(false)
        onWakeControl {
            stopSessionInternal("service stopped")
            wakeEngine?.shutdown()
            wakeEngine = null
            player.stop()
            server?.stop()
        }
        wakeControl.shutdown()
        loops?.cancel()
        scope.cancel()
        wakeLock?.release()
        super.onDestroy()
    }

    /** Activity is visible again. Reattach to a live session without restarting it. */
    fun onUiVisible() {
        uiVisible.set(true)
        if (!sessionOpen.get()) {
            ui.value = ui.value.copy(faceState = FaceState.IDLE, inputLevel = 0f, outputLevel = 0f)
        }
        onWakeControl { syncWakeListening() }
    }

    /**
     * Activity is finishing for real. Overlay occlusion must not call this.
     * Stop playback, the Realtime socket, the session mic, and wake-word listening.
     */
    fun onUiHidden() {
        uiVisible.set(false)
        ui.value = ui.value.copy(
            faceState = FaceState.IDLE,
            inputLevel = 0f,
            outputLevel = 0f,
            statusLine = null,
        )
        onWakeControl {
            stopSessionInternal("ui hidden")
            pauseWakeCapture()
            player.flush()
        }
    }

    fun onTap() {
        if (!uiVisible.get()) return
        onWakeControl {
            if (!uiVisible.get()) return@onWakeControl
            if (sessionOpen.get()) {
                interruptAndListen()
            } else {
                beginSession()
            }
        }
    }

    fun applySettings(settings: ParentSettings) {
        val previous = lastSettings
        lastSettings = settings.sanitized()
        uplink.voiceInterruptEnabled = lastSettings.voiceInterruptEnabled()
        silence = SilenceTimeout(lastSettings.silenceTimeoutSeconds * 1000L)
        ui.value = ui.value.copy(eyeColor = EyeColor.fromId(lastSettings.eyeColor))
        applyQuietHours()
        onWakeControl {
            val sessionActive = sessionOpen.get()
            val resetSession = SessionConfig.needsFreshSession(
                sessionOpen = sessionActive,
                activeModel = activeSessionModel ?: previous.realtimeModel,
                activeVoice = activeSessionVoice ?: previous.voice,
                next = lastSettings,
            )
            if (resetSession) {
                Log.i(TAG_WAKE, "model or voice changed; resetting active Realtime session")
                stopSessionInternal("model or voice changed")
            } else if (SessionConfig.needsTurnPauseUpdate(sessionActive, activeTurnPauseMs ?: previous.turnPauseMs, lastSettings)) {
                Log.i(TAG_WAKE, "turn pause changed; updating active Realtime session")
                sendSessionUpdate(includeVoice = false)
                activeTurnPauseMs = lastSettings.turnPauseMs
            } else if (sessionActive && previous.voiceInterruptEnabled() != lastSettings.voiceInterruptEnabled()) {
                restartSessionMic()
            }
            syncWakeListening()
        }
    }

    override fun settings(): ParentSettings = settingsRepo.load()
    override fun updateSettings(settings: ParentSettings) {
        settingsRepo.save(settings)
        applySettings(settings)
    }
    override fun apiKey(): String = settingsRepo.apiKey()
    override fun setApiKey(key: String) = settingsRepo.setApiKey(key)
    override fun memories(): MemoryStore = memoryStore
    override fun games(): GameHistoryStore = gameHistory
    override fun stopActiveSession() {
        onWakeControl {
            stopSessionInternal("parent stop")
            if (!uiVisible.get()) pauseWakeCapture()
        }
    }
    override fun status(): WatchStatus {
        val battery = getSystemService(BATTERY_SERVICE) as BatteryManager
        val quiet = QuietHours.decide(nowMinute(), lastSettings.quietConfig())
        return WatchStatus(
            batteryPercent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
            charging = battery.isCharging,
            wifiIp = wifiIp(),
            bluetoothSpeaker = AudioRouter.bluetoothSpeakerLabel(this),
            faceState = ui.value.faceState.name,
            mood = ui.value.mood.id,
            wakeEngine = wakeStatusLabel(),
            hasApiKey = settingsRepo.apiKey().isNotBlank(),
            settingsUrl = "http://${wifiIp()}:8080",
            quietHoursActive = quiet.active,
            configuredModel = lastSettings.realtimeModel,
            configuredVoice = lastSettings.voice,
            confirmedModel = confirmedModel,
            confirmedVoice = confirmedVoice,
            voiceInterrupt = lastSettings.voiceInterrupt,
            lastError = visibleLastError(),
            sessionConfigured = sessionUpdatedConfirmed,
        )
    }

    private fun beginSession() {
        if (!uiVisible.get()) return
        val key = settingsRepo.apiKey()
        if (key.isBlank()) {
            ui.value = ui.value.copy(mood = Mood.CURIOUS, statusLine = "Ask a grown-up to add the key")
            Log.i(TAG_WAKE, "wake ignored: OpenAI API key is missing")
            syncWakeListening()
            return
        }
        Log.i(TAG_WAKE, "stopping wake-word mic before Realtime AudioRecord starts")
        pauseWakeCapture()
        sessionOpen.set(true)
        sessionUpdatedConfirmed = false
        sessionConfigError = ""
        activeResponseInFlight = false
        handledCalls.clear()
        currentItemId = null
        receivedAudioMs = 0
        bedtimeMode = false
        replyTranscript.clear()
        silence.onSessionStarted()
        uplink.voiceInterruptEnabled = lastSettings.voiceInterruptEnabled()
        uplink.reset()
        ui.value = ui.value.copy(faceState = FaceState.LISTENING, mood = Mood.NEUTRAL, statusLine = null)
        player.flush()
        val client = RealtimeClient(object : RealtimeClient.Listener {
            override fun onOpen() = Unit
            override fun onEvent(event: RealtimeServerEvent) = handleEvent(event)
            override fun onClosed(reason: String) {
                if (sessionOpen.get()) {
                    recordError(reason)
                    stopSession(reason)
                }
            }
        })
        realtime = client
        activeSessionModel = lastSettings.realtimeModel
        activeSessionVoice = lastSettings.voice
        activeTurnPauseMs = lastSettings.turnPauseMs
        client.connect(key, lastSettings.realtimeModel, lastSettings.voice)
        startSessionMic()
    }

    private fun startSessionMic() {
        mic?.stop()
        val source = if (lastSettings.voiceInterruptEnabled()) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        mic = MicCapture(this, RealtimeProtocol.SAMPLE_RATE, source) { pcm, length ->
            val rms = PcmMath.rmsLevel(pcm, length)
            ui.value = ui.value.copy(inputLevel = rms * 3.2f)
            if (!sessionOpen.get()) return@MicCapture
            val now = System.currentTimeMillis()
            if (uplink.voiceInterruptEnabled && uplink.isGated(now)) {
                uplink.rememberGatedMic(pcm, length)
                val barge = uplink.observeBargeIn(
                    rms = rms,
                    nowMs = now,
                    bluetoothSpeaker = AudioRouter.bluetoothA2dpActive(this),
                )
                val sample = uplink.lastBargeSample
                if (barge) {
                    Log.i(
                        TAG_AUDIO,
                        "barge-in triggered micRms=${sample.micRms} threshold=${sample.threshold} bleed=${sample.bleed}",
                    )
                    onWakeControl { interruptAndListen(replayBufferedMic = true) }
                    return@MicCapture
                } else if (now - lastBargeLogMs >= 1000L) {
                    lastBargeLogMs = now
                    Log.i(
                        TAG_AUDIO,
                        "barge check micRms=${sample.micRms} threshold=${sample.threshold} bleed=${sample.bleed}",
                    )
                }
            }
            dispatchUplink(pcm, length)
        }.also { it.start() }
    }

    private fun restartSessionMic() {
        if (!sessionOpen.get()) return
        Log.i(TAG_WAKE, "restarting session mic for voice-interrupt=${lastSettings.voiceInterrupt}")
        startSessionMic()
    }

    private fun handleEvent(event: RealtimeServerEvent) {
        if (!sessionOpen.get()) return
        val now = System.currentTimeMillis()
        when (event) {
            is RealtimeServerEvent.SessionCreated -> {
                lastError = ""
                sessionConfigError = ""
                confirmSession(event.model, event.voice)
                sendSessionUpdate(includeVoice = true)
            }
            is RealtimeServerEvent.SessionUpdated -> {
                sessionUpdatedConfirmed = true
                sessionConfigError = ""
                confirmSession(event.model, event.voice)
            }
            RealtimeServerEvent.SpeechStarted -> {
                // Ignore VAD hits while our own playback (or its cooldown tail) is gated.
                if (uplink.isGated(now)) return
                silence.onUserSpeech()
                ui.value = ui.value.copy(
                    faceState = FaceState.LISTENING,
                    mood = if (bedtimeMode) Mood.SLEEPY else Mood.NEUTRAL,
                )
            }
            RealtimeServerEvent.SpeechStopped -> {
                if (uplink.isGated(now)) return
                silence.onThinking()
                ui.value = ui.value.copy(faceState = FaceState.THINKING)
            }
            RealtimeServerEvent.ResponseCreated -> {
                activeResponseInFlight = true
                receivedAudioMs = 0
                replyTranscript.clear()
                player.resetResponsePlayedMs()
                ui.value = ui.value.copy(faceState = FaceState.THINKING)
            }
            is RealtimeServerEvent.AudioDelta -> {
                if (event.itemId != null && event.itemId != currentItemId) {
                    currentItemId = event.itemId
                    receivedAudioMs = 0
                    player.resetResponsePlayedMs()
                } else if (event.itemId != null) {
                    currentItemId = event.itemId
                }
                receivedAudioMs += RealtimeProtocol.pcmDurationMs(event.pcm.size)
                uplink.onAssistantAudioStarted()
                if (ui.value.faceState != FaceState.TALKING) {
                    silence.onAssistantPlaybackStarted()
                    ui.value = ui.value.copy(faceState = FaceState.TALKING)
                }
                player.enqueue(event.pcm)
                dispatchUplink(null)
            }
            is RealtimeServerEvent.AudioDone -> {
                uplink.onAssistantAudioComplete(now)
                dispatchUplink(null)
            }
            is RealtimeServerEvent.FunctionCall -> Unit
            is RealtimeServerEvent.ResponseDone -> {
                activeResponseInFlight = false
                if (event.functionCalls.isNotEmpty() && event.status != "cancelled") {
                    ui.value = ui.value.copy(faceState = FaceState.THINKING)
                    scope.launch(Dispatchers.IO) {
                        event.functionCalls.forEach { executeCall(it) }
                        realtime?.send(RealtimeProtocol.createResponse())
                    }
                } else if (event.status != "cancelled") {
                    uplink.onAssistantAudioComplete(now)
                    dispatchUplink(null)
                    if (!player.isPlaying() && !uplink.isGated(System.currentTimeMillis())) {
                        silence.onAssistantPlaybackDrained(System.currentTimeMillis())
                    }
                }
            }
            is RealtimeServerEvent.TranscriptDelta -> {
                replyTranscript.append(event.text)
                val spoken = replyTranscript.toString()
                if (ReplyExpression.isBedtime(spoken)) {
                    bedtimeMode = true
                    setMood(Mood.SLEEPY)
                } else {
                    setMood(ui.value.mood)
                }
            }
            is RealtimeServerEvent.Error -> {
                Log.e(TAG_REALTIME, "realtime error: ${event.message}")
                recordError(event.message)
                ui.value = ui.value.copy(statusLine = visibleLastError())
            }
            else -> Unit
        }
    }

    private fun executeCall(call: RealtimeServerEvent.FunctionCall) {
        if (call.callId.isBlank() || !handledCalls.add(call.callId)) return
        val output = tools.execute(call.name, call.arguments)
        realtime?.send(RealtimeProtocol.functionOutput(call.callId, output))
    }

    private fun dispatchUplink(pcm: ByteArray? = null, length: Int = pcm?.size ?: 0) {
        val now = System.currentTimeMillis()
        val step = uplink.poll(now)
        if (step.clearInputBuffer) {
            realtime?.send(RealtimeProtocol.clearInputAudioBuffer())
        }
        if (step.playbackCycleFinished) {
            silence.onAssistantPlaybackDrained(now)
            if (ui.value.faceState == FaceState.TALKING) {
                ui.value = ui.value.copy(
                    faceState = FaceState.LISTENING,
                    outputLevel = 0f,
                    mood = if (bedtimeMode) Mood.SLEEPY else Mood.NEUTRAL,
                )
            }
        }
        if (pcm != null && length > 0 && step.forwardMic && sessionOpen.get()) {
            realtime?.send(RealtimeProtocol.appendAudio(pcm, length))
        }
    }

    private fun interruptAndListen(replayBufferedMic: Boolean = false) {
        val now = System.currentTimeMillis()
        val interrupting = player.isPlaying() ||
            ui.value.faceState == FaceState.TALKING ||
            uplink.isGated(now)
        if (!interrupting) {
            ui.value = ui.value.copy(faceState = FaceState.LISTENING)
            silence.onUserSpeech()
            return
        }
        val replay = if (replayBufferedMic) uplink.takeReplayFrames() else emptyList()
        val played = player.playedMs()
        val truncateMs = RealtimeProtocol.truncateEndMs(played, receivedAudioMs)
        player.flush()
        if (activeResponseInFlight) {
            realtime?.send(RealtimeProtocol.cancelResponse())
            activeResponseInFlight = false
        }
        val itemId = currentItemId
        if (itemId != null && truncateMs != null) {
            realtime?.send(RealtimeProtocol.truncate(itemId, truncateMs))
        }
        currentItemId = null
        receivedAudioMs = 0
        uplink.onTapInterrupt()
        dispatchUplink(null)
        replay.forEach { frame ->
            realtime?.send(RealtimeProtocol.appendAudio(frame))
        }
        silence.onUserSpeech()
        ui.value = ui.value.copy(
            faceState = FaceState.LISTENING,
            outputLevel = 0f,
            mood = if (bedtimeMode) Mood.SLEEPY else Mood.NEUTRAL,
        )
    }

    private fun recordError(message: String) {
        if (!sessionUpdatedConfirmed) {
            if (sessionConfigError.isBlank()) sessionConfigError = message
            lastError = sessionConfigError
            return
        }
        lastError = message
    }

    private fun visibleLastError(): String {
        return if (!sessionUpdatedConfirmed && sessionConfigError.isNotBlank()) {
            sessionConfigError
        } else {
            lastError
        }
    }

    private fun sendSessionUpdate(includeVoice: Boolean = true) {
        val instructions = KidPrompt.sessionInstructions(
            memoriesBlock = memoryStore.asPromptBlock(),
            customAdditions = lastSettings.customPromptAdditions,
        )
        realtime?.send(
            RealtimeProtocol.sessionUpdate(
                instructions = instructions,
                voice = lastSettings.voice,
                toolsJson = ToolSchemas.definitions(),
                model = lastSettings.realtimeModel,
                turnPauseMs = lastSettings.turnPauseMs,
                includeVoice = includeVoice,
            ),
        )
        activeTurnPauseMs = lastSettings.turnPauseMs
    }

    private fun stopSession(reason: String) {
        onWakeControl { stopSessionInternal(reason) }
    }

    private fun stopSessionInternal(reason: String) {
        val wasOpen = sessionOpen.getAndSet(false)
        mic?.stop()
        mic = null
        realtime?.close()
        realtime = null
        activeSessionModel = null
        activeSessionVoice = null
        activeTurnPauseMs = null
        activeResponseInFlight = false
        player.flush()
        uplink.reset()
        Log.i(TAG_WAKE, "session stopped: $reason")
        if (!wasOpen && ui.value.faceState == FaceState.IDLE) {
            syncWakeListening()
            return
        }
        ui.value = ui.value.copy(
            faceState = FaceState.IDLE,
            mood = if (bedtimeMode) Mood.SLEEPY else Mood.NEUTRAL,
            inputLevel = 0f,
            outputLevel = 0f,
            statusLine = null,
        )
        if (bedtimeMode) {
            scope.launch {
                delay(1800)
                if (!sessionOpen.get()) ui.value = ui.value.copy(mood = Mood.NEUTRAL)
            }
        }
        syncWakeListening()
    }

    private fun syncWakeListening() {
        if (!uiVisible.get() || sessionOpen.get()) {
            Log.i(TAG_WAKE, "wake listen skipped uiVisible=${uiVisible.get()} sessionOpen=${sessionOpen.get()}")
            pauseWakeCapture()
            return
        }
        val engine = ensureWakeEngine()
        Log.i(TAG_WAKE, "starting idle wake-word listener status=${engine.status()}")
        engine.start {
            Log.i(TAG_WAKE, "wake word accepted; opening Realtime session")
            onWakeControl { beginSession() }
        }
    }

    private fun pauseWakeCapture() {
        wakeEngine?.pause()
    }

    private fun ensureWakeEngine(): WakeWordEngine {
        val existing = wakeEngine
        if (existing != null) return existing
        return WakeWordEngineFactory.create(this) { lastSettings }.also { wakeEngine = it }
    }

    private fun confirmSession(model: String?, voice: String?) {
        if (!model.isNullOrBlank()) confirmedModel = model
        if (!voice.isNullOrBlank()) confirmedVoice = voice
        if (confirmedModel.isNotBlank() || confirmedVoice.isNotBlank()) {
            Log.i(TAG_REALTIME, "session confirmed model=$confirmedModel voice=$confirmedVoice")
        }
    }

    private fun wakeStatusLabel(): String {
        return when {
            sessionOpen.get() -> "sherpa-onnx · paused"
            wakeEngine != null -> wakeEngine?.status() ?: "sherpa-onnx · stopped"
            else -> "sherpa-onnx · loading"
        }
    }

    private fun onWakeControl(block: () -> Unit) {
        try {
            wakeControl.execute {
                try {
                    block()
                } catch (error: Exception) {
                    Log.i(TAG_WAKE, "wake control failed: ${error.message}")
                }
            }
        } catch (_: RejectedExecutionException) {
            Log.i(TAG_WAKE, "wake control ignored after shutdown")
        }
    }

    private fun setMood(mood: Mood) {
        val resolved = ReplyExpression.resolve(mood, replyTranscript.toString(), bedtimeMode)
        ui.value = ui.value.copy(mood = resolved)
        if (resolved == Mood.SLEEPY) bedtimeMode = true
    }

    private fun startTimer(label: String, seconds: Int) {
        timerJob?.cancel()
        timerJob = scope.launch {
            var remaining = seconds
            while (isActive && remaining >= 0) {
                ui.value = ui.value.copy(
                    timer = TimerUi(label, seconds, remaining, finished = remaining == 0),
                )
                if (remaining == 0) {
                    player.playChime()
                    delay(2500)
                    ui.value = ui.value.copy(timer = null)
                    break
                }
                delay(1000)
                remaining--
            }
        }
    }

    private fun startHousekeeping() {
        loops = scope.launch {
            var keepAliveElapsed = 0L
            while (isActive) {
                delay(1000)
                applyQuietHours()
                if (sessionOpen.get()) {
                    dispatchUplink(null)
                    if (silence.shouldDisconnect(System.currentTimeMillis())) {
                        stopSession("silence timeout")
                    }
                }
                keepAliveElapsed += 1000
                if (uiVisible.get() && lastSettings.bluetoothKeepAlive && keepAliveElapsed >= 9 * 60 * 1000L) {
                    keepAliveElapsed = 0
                    if (!sessionOpen.get()) player.playKeepAlivePulse()
                }
            }
        }
    }

    private fun applyQuietHours() {
        val decision = QuietHours.decide(nowMinute(), lastSettings.quietConfig())
        ui.value = ui.value.copy(dimmed = decision.active)
        player.setVolumeScale(decision.volumeCap)
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (max * decision.volumeCap).toInt().coerceAtLeast(1)
        if (decision.active && audio.getStreamVolume(AudioManager.STREAM_MUSIC) > target) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    private fun startParentServer() {
        val api = SettingsApi(this)
        server = ParentSettingsServer(api).also {
            it.start(NanoTimeout, false)
        }
    }

    private fun startInForeground() {
        val launch = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, BlinkBotApp.CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_blink_eye)
            .setContentIntent(launch)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                7,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(7, notification)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "blinkbot:companion").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun nowMinute(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    private fun wifiIp(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "0.0.0.0"
            for (intf in interfaces) {
                for (addr in intf.inetAddresses) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: continue
                    }
                }
            }
        } catch (_: Exception) {
        }
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val ip = wifi.connectionInfo.ipAddress
        if (ip == 0) return "0.0.0.0"
        return listOf(ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff).joinToString(".")
    }

    companion object {
        private const val NanoTimeout = 10_000
        private const val TAG_WAKE = "BlinkBotWake"
        private const val TAG_AUDIO = "BlinkBotAudio"
        private const val TAG_REALTIME = "BlinkBotRealtime"

        fun start(context: Context) {
            val intent = Intent(context, BlinkBotService::class.java)
            context.startForegroundService(intent)
        }
    }
}
