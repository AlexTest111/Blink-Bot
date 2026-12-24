package com.blinkbot.wear

import com.blinkbot.wear.face.ActivityHideReason
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.SessionSurvivalPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSurvivalPolicyTest {
    @Test
    fun keepScreenOnWhileForegroundTalkingChargingOrKiosk() {
        assertTrue(
            SessionSurvivalPolicy.shouldKeepScreenOn(
                activityInForeground = true,
                faceState = FaceState.IDLE,
                charging = false,
                kioskEnabled = false,
            ),
        )
        for (state in listOf(FaceState.LISTENING, FaceState.THINKING, FaceState.TALKING)) {
            assertTrue(
                SessionSurvivalPolicy.shouldKeepScreenOn(
                    activityInForeground = true,
                    faceState = state,
                    charging = false,
                    kioskEnabled = false,
                ),
            )
        }
        assertTrue(
            SessionSurvivalPolicy.shouldKeepScreenOn(
                activityInForeground = true,
                faceState = FaceState.IDLE,
                charging = true,
                kioskEnabled = false,
            ),
        )
        assertTrue(
            SessionSurvivalPolicy.shouldKeepScreenOn(
                activityInForeground = true,
                faceState = FaceState.TALKING,
                charging = true,
                kioskEnabled = true,
            ),
        )
    }

    @Test
    fun overlayPauseStopAndLeaveDoNotStopNova() {
        assertFalse(SessionSurvivalPolicy.shouldStopActiveSession(ActivityHideReason.PAUSE))
        assertFalse(SessionSurvivalPolicy.shouldStopActiveSession(ActivityHideReason.STOP))
        assertFalse(SessionSurvivalPolicy.shouldStopActiveSession(ActivityHideReason.USER_LEAVE))
        assertFalse(SessionSurvivalPolicy.shouldStopActiveSession(ActivityHideReason.DESTROY_RECREATE))
        assertTrue(SessionSurvivalPolicy.shouldStopActiveSession(ActivityHideReason.DESTROY_FINISH))
        assertFalse(
            SessionSurvivalPolicy.shouldStopActiveSession(
                SessionSurvivalPolicy.hideReason(finishing = false, changingConfigurations = false),
            ),
        )
        assertTrue(
            SessionSurvivalPolicy.shouldStopActiveSession(
                SessionSurvivalPolicy.hideReason(finishing = true, changingConfigurations = false),
            ),
        )
    }
}
