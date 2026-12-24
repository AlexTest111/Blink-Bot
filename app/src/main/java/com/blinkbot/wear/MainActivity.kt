package com.blinkbot.wear

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.IBinder
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.FaceUiState
import com.blinkbot.wear.face.SessionSurvivalPolicy
import com.blinkbot.wear.kiosk.KioskController
import com.blinkbot.wear.service.BlinkBotService
import com.blinkbot.wear.settings.WatchStatus
import com.blinkbot.wear.ui.EyeFaceCanvas
import com.blinkbot.wear.ui.ParentStatusScreen
import com.blinkbot.wear.ui.PinPadScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private var service: BlinkBotService? = null
    private val serviceState = MutableStateFlow<BlinkBotService?>(null)
    private var uiStarted = false
    private var serviceBound = false
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { bindAndStart() }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val local = (binder as BlinkBotService.LocalBinder).service()
            service = local
            serviceState.value = local
            if (uiStarted) local.onUiVisible()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            serviceState.value = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepScreenAwake()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        requestNeededPermissions()
        setContent {
            val bound by serviceState.collectAsStateWithLifecycle()
            val faceFlow = bound?.faceState ?: remember { MutableStateFlow(FaceUiState()) }
            val face by faceFlow.collectAsStateWithLifecycle()
            var overlay by remember { mutableStateOf(Overlay.NONE) }
            var hold by remember { mutableFloatStateOf(0f) }
            val accent = Color(face.eyeColor.argb)

            LaunchedEffect(face.dimmed, face.faceState) {
                val params = window.attributes
                params.screenBrightness = if (face.dimmed) {
                    0.18f
                } else {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                window.attributes = params
                keepScreenAwake(face.faceState)
            }

            when (overlay) {
                Overlay.PIN -> PinPadScreen(
                    accent = accent,
                    checkPin = { pin -> pin == (bound?.settings()?.parentPin ?: "2468") },
                    onSuccess = { overlay = Overlay.STATUS },
                    onCancel = { overlay = Overlay.NONE },
                )
                Overlay.STATUS -> ParentStatusScreen(
                    status = bound?.status() ?: emptyStatus(),
                    accent = accent,
                    onExitKiosk = {
                        KioskController.disableLockTask(this)
                        overlay = Overlay.NONE
                    },
                    onClose = { overlay = Overlay.NONE },
                )
                Overlay.NONE -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bound) {
                            awaitEachGesture {
                                awaitFirstDown()
                                val start = System.currentTimeMillis()
                                var longPress = false
                                while (true) {
                                    val elapsed = System.currentTimeMillis() - start
                                    hold = (elapsed / 5000f).coerceIn(0f, 1f)
                                    if (elapsed >= 5000L) {
                                        longPress = true
                                        overlay = Overlay.PIN
                                        break
                                    }
                                    val event = withTimeoutOrNull(40) { awaitPointerEvent() }
                                    if (event != null && event.changes.all { !it.pressed }) break
                                }
                                hold = 0f
                                if (!longPress) bound?.onTap()
                            }
                        },
                ) {
                    EyeFaceCanvas(face.copy(holdProgress = hold))
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        uiStarted = true
        keepScreenAwake()
        service?.onUiVisible()
    }

    override fun onResume() {
        super.onResume()
        uiStarted = true
        keepScreenAwake()
        if (service == null && !serviceBound) {
            bindAndStart()
        } else {
            service?.onUiVisible()
        }
        val settings = service?.settings()
        if (settings?.kioskEnabled != false) {
            KioskController.enableLockTask(this)
        }
    }

    override fun onPause() {
        keepScreenAwake()
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
    }

    override fun onStop() {
        // Charging docks, notifications, and ambient transitions can stop the
        // activity without ending the conversation. Keep Nova talking.
        super.onStop()
    }

    override fun onDestroy() {
        val reason = SessionSurvivalPolicy.hideReason(isFinishing, isChangingConfigurations)
        if (SessionSurvivalPolicy.shouldStopActiveSession(reason)) {
            uiStarted = false
            service?.onUiHidden()
        }
        if (serviceBound) {
            try {
                unbindService(connection)
            } catch (_: Exception) {
            }
            serviceBound = false
        }
        super.onDestroy()
    }

    private fun keepScreenAwake(faceState: FaceState = service?.faceState?.value?.faceState ?: FaceState.IDLE) {
        val charging = isCharging()
        val kiosk = service?.settings()?.kioskEnabled != false
        if (!SessionSurvivalPolicy.shouldKeepScreenOn(true, faceState, charging, kiosk)) return
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.keepScreenOn = true
    }

    private fun isCharging(): Boolean {
        val battery = getSystemService(BatteryManager::class.java) ?: return false
        return battery.isCharging
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (android.os.Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
        if (android.os.Build.VERSION.SDK_INT >= 31) needed += Manifest.permission.BLUETOOTH_CONNECT
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) bindAndStart() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun bindAndStart() {
        BlinkBotService.start(this)
        if (!serviceBound) {
            serviceBound = bindService(
                Intent(this, BlinkBotService::class.java),
                connection,
                Context.BIND_AUTO_CREATE,
            )
        }
    }

    private fun emptyStatus() = WatchStatus(
        batteryPercent = 0,
        charging = false,
        wifiIp = "0.0.0.0",
        bluetoothSpeaker = "Watch speaker",
        faceState = "IDLE",
        mood = "neutral",
        wakeEngine = "none",
        hasApiKey = false,
        settingsUrl = "http://0.0.0.0:8080",
        quietHoursActive = false,
        configuredModel = "",
        configuredVoice = "",
        confirmedModel = "",
        confirmedVoice = "",
        voiceInterrupt = "on",
        lastError = "",
        sessionConfigured = false,
    )

    private enum class Overlay { NONE, PIN, STATUS }
}
