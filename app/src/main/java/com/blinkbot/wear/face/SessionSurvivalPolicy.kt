package com.blinkbot.wear.face

/**
 * Screen-keep-on and session-survival rules for Wear OS overlays.
 * Charging docks, ambient transitions, and notifications must not drop Nova mid-talk.
 */
enum class ActivityHideReason {
    PAUSE,
    STOP,
    USER_LEAVE,
    DESTROY_RECREATE,
    DESTROY_FINISH,
}

object SessionSurvivalPolicy {
    fun shouldKeepScreenOn(
        activityInForeground: Boolean,
        faceState: FaceState,
        charging: Boolean,
        kioskEnabled: Boolean,
    ): Boolean {
        if (!activityInForeground) return false
        if (charging || kioskEnabled) return true
        if (faceState != FaceState.IDLE) return true
        return true
    }

    fun shouldStopActiveSession(reason: ActivityHideReason): Boolean {
        return reason == ActivityHideReason.DESTROY_FINISH
    }

    fun hideReason(finishing: Boolean, changingConfigurations: Boolean): ActivityHideReason {
        return when {
            changingConfigurations -> ActivityHideReason.DESTROY_RECREATE
            finishing -> ActivityHideReason.DESTROY_FINISH
            else -> ActivityHideReason.STOP
        }
    }
}
