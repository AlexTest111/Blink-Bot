package com.blinkbot.wear.face

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Allocation-light eye animation for Nova.
 * Springs, saccades, and blinks are deterministic so unit tests can replay them.
 */
class EyeMotion {
    val left = EyePose()
    val right = EyePose()
    var verticalShift: Float = 0.02f
        private set
    var sparkle: Float = 0f
        private set
    var blush: Float = 0f
        private set
    var useArcEyes: Boolean = false
        private set

    private val leftSpring = PoseSprings()
    private val rightSpring = PoseSprings()
    private val shiftSpring = Spring(0.02f)
    private val leftTarget = EyePose()
    private val rightTarget = EyePose()
    private var initialized = false
    private var lastMood: Mood = Mood.NEUTRAL
    private var lastFace: FaceState = FaceState.IDLE
    private var surpriseBoost = 0f

    fun reset(state: FaceUiState, time: Float = 0f) {
        lastMood = state.mood
        lastFace = state.faceState
        surpriseBoost = if (state.mood == Mood.SURPRISED) 0.12f else 0f
        fillTargets(state, time)
        leftSpring.snap(leftTarget)
        rightSpring.snap(rightTarget)
        shiftSpring.snap(sharedShift(state, time))
        leftSpring.write(left)
        rightSpring.write(right)
        left.showPupil = leftTarget.showPupil
        right.showPupil = rightTarget.showPupil
        applyBlinkAndAudio(state, time)
        verticalShift = shiftSpring.value
        initialized = true
    }

    fun step(dt: Float, time: Float, state: FaceUiState) {
        if (!initialized) {
            reset(state, time)
            return
        }
        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (state.mood != lastMood) {
            if (state.mood == Mood.SURPRISED) surpriseBoost = 0.14f
            lastMood = state.mood
        }
        if (state.faceState != lastFace) {
            lastFace = state.faceState
        }
        surpriseBoost = (surpriseBoost - clampedDt * 0.55f).coerceAtLeast(0f)
        fillTargets(state, time)
        leftSpring.chase(leftTarget, clampedDt)
        rightSpring.chase(rightTarget, clampedDt)
        shiftSpring.chase(sharedShift(state, time), clampedDt, omega = 11f)
        leftSpring.write(left)
        rightSpring.write(right)
        left.showPupil = leftTarget.showPupil
        right.showPupil = rightTarget.showPupil
        applyBlinkAndAudio(state, time)
        verticalShift = shiftSpring.value + audioBob(state, time)
    }

    private fun fillTargets(state: FaceUiState, time: Float) {
        val gaze = gazeAt(time, state.faceState, state.mood)
        basePose(leftTarget, state, time, gaze, leftEye = true)
        basePose(rightTarget, state, time, gaze, leftEye = false)
        applyMood(leftTarget, state, time, leftEye = true)
        applyMood(rightTarget, state, time, leftEye = false)
        if (state.mood == Mood.SLEEPY) {
            applySleepy(leftTarget, time)
            applySleepy(rightTarget, time)
        }
        sparkle = when (state.mood) {
            Mood.EXCITED, Mood.HAPPY, Mood.LAUGHING -> 1f
            Mood.SILLY, Mood.PROUD -> 0.45f
            else -> 0f
        }
        blush = when (state.mood) {
            Mood.HAPPY, Mood.LAUGHING -> 0.85f
            Mood.EXCITED -> 0.7f
            Mood.SILLY -> 0.35f
            else -> if (state.faceState == FaceState.TALKING) 0.28f else 0.08f
        }
        useArcEyes = state.mood == Mood.SLEEPY ||
            leftTarget.smile >= 0.82f ||
            rightTarget.smile >= 0.82f
    }

    private fun basePose(
        pose: EyePose,
        state: FaceUiState,
        time: Float,
        gaze: Gaze,
        leftEye: Boolean,
    ) {
        pose.showPupil = true
        pose.pupilX = gaze.x
        pose.pupilY = gaze.y
        pose.brow = 0f
        pose.shiftY = 0f
        pose.pupilScale = 1f
        when (state.faceState) {
            FaceState.IDLE -> {
                pose.open = 1f
                pose.widthScale = 1f
                pose.heightScale = 1f
                pose.smile = 0.18f
                pose.glow = 1f
                pose.upperLid = 0.02f
                pose.lowerLid = 0.04f
            }
            FaceState.LISTENING -> {
                pose.open = 1f
                pose.widthScale = 1.03f
                pose.heightScale = 1.07f
                pose.smile = 0.12f
                pose.glow = 1.06f
                pose.upperLid = 0f
                pose.lowerLid = 0.03f
                pose.brow = 0.18f
                pose.pupilScale = 1.08f
                pose.pupilY = gaze.y - 0.04f
            }
            FaceState.THINKING -> {
                if (leftEye) {
                    pose.open = 1f
                    pose.widthScale = 1.06f
                    pose.heightScale = 1.05f
                    pose.brow = 0.78f
                    pose.shiftY = -0.014f
                } else {
                    pose.open = 0.96f
                    pose.widthScale = 0.96f
                    pose.heightScale = 0.98f
                    pose.brow = 0.32f
                    pose.shiftY = 0.006f
                }
                pose.smile = 0.08f
                pose.glow = 0.98f
                pose.upperLid = 0.03f
                pose.lowerLid = 0.04f
            }
            FaceState.TALKING -> {
                pose.open = 0.98f
                pose.widthScale = 1.02f
                pose.heightScale = 1f
                pose.smile = 0.28f
                pose.glow = 1.02f
                pose.upperLid = 0.02f
                pose.lowerLid = 0.06f
            }
        }
    }

    private fun applyMood(pose: EyePose, state: FaceUiState, time: Float, leftEye: Boolean) {
        when (state.mood) {
            Mood.NEUTRAL -> Unit
            Mood.HAPPY -> {
                pose.smile = 0.90f
                pose.lowerLid = 0.22f
                pose.upperLid = 0.02f
                pose.open = 0.98f
                pose.brow = 0f
                pose.glow = 1.08f
            }
            Mood.EXCITED -> {
                pose.open = 1f
                pose.heightScale *= 1.08f
                pose.glow = 1.14f
                pose.pupilY -= 0.08f
                pose.showPupil = true
                pose.upperLid = 0f
            }
            Mood.LAUGHING -> {
                pose.smile = 1f
                pose.lowerLid = 0.58f
                pose.upperLid = 0.28f
                pose.open = 0.48f
                pose.brow = 0f
                pose.shiftY += sin(time * 11f) * 0.008f
            }
            Mood.CURIOUS -> {
                if (leftEye) {
                    pose.widthScale *= 1.08f
                    pose.heightScale *= 1.06f
                    pose.brow = 0.72f
                    pose.shiftY -= 0.008f
                } else {
                    pose.widthScale *= 0.96f
                    pose.brow = 0.28f
                }
                pose.pupilX = 0.34f + gazeNudge(time, 3)
                pose.pupilY = -0.16f
                pose.open = 0.96f
                pose.showPupil = true
            }
            Mood.SURPRISED -> {
                pose.open = 1.02f + surpriseBoost
                pose.widthScale *= 1.05f
                pose.heightScale *= 1.10f
                pose.pupilScale = 0.82f
                pose.pupilY = 0f
                pose.upperLid = 0f
                pose.lowerLid = 0f
                pose.showPupil = true
            }
            Mood.SILLY -> {
                pose.pupilX = sin(time * 3.1f + if (leftEye) 0f else 1.3f) * 0.52f
                pose.pupilY = 0.18f + sin(time * 2.2f + if (leftEye) 0.4f else 1.1f) * 0.16f
                pose.smile = 0.58f
                pose.showPupil = true
                val winkCycle = time % 3.6f
                val winkLeft = ((time / 3.6f).toInt() % 2) == 0
                if (winkLeft == leftEye && winkCycle > 3.28f) {
                    val t = ((winkCycle - 3.28f) / 0.32f).coerceIn(0f, 1f)
                    val close = if (t < 0.45f) t / 0.45f else (1f - t) / 0.55f
                    pose.upperLid = 0.15f + close * 0.8f
                    pose.open *= (1f - close * 0.85f)
                }
            }
            Mood.PROUD -> {
                pose.upperLid = 0.10f
                pose.lowerLid = 0.10f
                pose.open = 0.96f
                pose.smile = if (leftEye) 0.52f else 0.34f
                pose.brow = -0.18f
                pose.pupilY = -0.04f
                pose.showPupil = true
            }
            Mood.SPOOKY -> {
                pose.open = 0.82f
                pose.glow = 0.62f + 0.28f * abs(sin(time * 16.5f))
                pose.pupilY = 0.10f
                pose.brow = 0.88f
                pose.heightScale *= 0.92f
                pose.showPupil = true
            }
            Mood.SLEEPY -> Unit
        }
        if (state.faceState == FaceState.TALKING && state.mood == Mood.HAPPY) {
            pose.smile = pose.smile.coerceAtLeast(0.88f)
            pose.lowerLid = pose.lowerLid.coerceAtLeast(0.24f)
            pose.upperLid = 0.02f
            pose.open = 0.98f
        }
    }

    private fun applySleepy(pose: EyePose, time: Float) {
        pose.open = 0.34f + 0.04f * sin(time * 0.7f)
        pose.upperLid = 0.64f
        pose.lowerLid = 0.22f
        pose.smile = 0.12f
        pose.glow = 0.62f
        pose.showPupil = false
        pose.pupilY = 0.16f
        pose.heightScale = 0.78f
        pose.shiftY += sin(time * 0.55f) * 0.01f
    }

    private fun applyBlinkAndAudio(state: FaceUiState, time: Float) {
        val sleepy = state.mood == Mood.SLEEPY
        val blink = blinkAmount(time, sleepy)
        left.blink = blink
        right.blink = blink
        squashBlink(left, blink)
        squashBlink(right, blink)
        if (state.faceState == FaceState.LISTENING) {
            val level = state.inputLevel.coerceIn(0f, 1f)
            left.pupilScale *= 1f + level * 0.22f
            right.pupilScale *= 1f + level * 0.22f
            left.glow *= 1f + level * 0.16f
            right.glow *= 1f + level * 0.16f
        }
        if (state.faceState == FaceState.TALKING) {
            val level = state.outputLevel.coerceIn(0f, 1f)
            val squash = 1f - level * 0.08f
            val stretch = 1f + level * 0.07f
            left.heightScale *= squash
            right.heightScale *= squash
            left.widthScale *= stretch
            right.widthScale *= stretch
            left.glow *= 0.92f + level * 0.22f
            right.glow *= 0.92f + level * 0.22f
        }
        left.open = left.open.coerceIn(0.06f, 1.18f)
        right.open = right.open.coerceIn(0.06f, 1.18f)
        useArcEyes = state.mood != Mood.SLEEPY && (left.smile >= 0.82f || right.smile >= 0.82f)
        if (state.mood == Mood.SLEEPY) useArcEyes = false
    }

    private fun squashBlink(pose: EyePose, blink: Float) {
        if (blink <= 0f) return
        pose.open *= (1f - blink * 0.94f).coerceAtLeast(0.06f)
        pose.heightScale *= (1f - blink * 0.88f).coerceAtLeast(0.08f)
        pose.widthScale *= 1f + blink * 0.10f
        pose.upperLid = (pose.upperLid + blink * 0.7f).coerceAtMost(1f)
    }

    private fun sharedShift(state: FaceUiState, time: Float): Float {
        val sleepy = state.mood == Mood.SLEEPY
        return when {
            sleepy -> 0.045f + sin(time * 0.55f) * 0.012f
            state.faceState == FaceState.IDLE -> 0.012f + sin(time * 1.35f) * 0.009f
            state.faceState == FaceState.LISTENING -> -0.016f
            state.faceState == FaceState.THINKING -> -0.028f + sin(time * 1.05f) * 0.012f
            else -> -0.018f
        }
    }

    private fun audioBob(state: FaceUiState, time: Float): Float {
        return when (state.faceState) {
            FaceState.LISTENING -> -state.inputLevel.coerceIn(0f, 1f) * 0.012f
            FaceState.TALKING -> sin(time * 13.5f) * state.outputLevel.coerceIn(0f, 1f) * 0.014f
            else -> 0f
        }
    }

    companion object {
        fun hash01(seed: Int): Float {
            var x = seed * 747796405 + 289133645
            x = ((x ushr ((x ushr 28) + 4)) xor x) * 277803737
            x = (x ushr 22) xor x
            return ((x ushr 8) and 0x00FFFFFF) / 16777215f
        }

        fun blinkInterval(index: Int, sleepy: Boolean): Float {
            val span = if (sleepy) 1.8f else 2.8f
            val base = if (sleepy) 3.4f else 2.4f
            return base + hash01(index * 31 + 11) * span
        }

        fun isDoubleBlink(index: Int, sleepy: Boolean): Boolean {
            return !sleepy && hash01(index * 17 + 5) < 0.18f
        }

        fun blinkAmount(time: Float, sleepy: Boolean): Float {
            if (time <= 0f) return 0f
            var cursor = 0f
            var index = 0
            var amount = 0f
            val closeDur = if (sleepy) 0.18f else 0.07f
            val openDur = if (sleepy) 0.30f else 0.15f
            while (index < 4096) {
                val start = cursor + blinkInterval(index, sleepy)
                amount = maxOf(amount, blinkEnvelope(time, start, closeDur, openDur))
                cursor = start
                if (isDoubleBlink(index, sleepy)) {
                    val second = start + closeDur + openDur + 0.09f
                    amount = maxOf(amount, blinkEnvelope(time, second, closeDur, openDur))
                    cursor = second
                }
                if (cursor > time + 0.6f) break
                index++
            }
            return amount.coerceIn(0f, 1f)
        }

        fun blinkEnvelope(time: Float, start: Float, closeDur: Float, openDur: Float): Float {
            val t = time - start
            if (t < 0f || t > closeDur + openDur) return 0f
            return if (t <= closeDur) {
                val u = (t / closeDur).coerceIn(0f, 1f)
                u * u
            } else {
                val u = ((t - closeDur) / openDur).coerceIn(0f, 1f)
                val ease = 1f - u * u * (3f - 2f * u)
                val elastic = ease * (1f + 0.10f * sin(u * PI.toFloat()))
                elastic.coerceIn(0f, 1f)
            }
        }

        fun gazeAt(time: Float, faceState: FaceState, mood: Mood): Gaze {
            if (mood == Mood.SLEEPY) {
                return Gaze(sin(time * 0.35f) * 0.10f, 0.18f + sin(time * 0.28f) * 0.04f)
            }
            if (mood == Mood.SILLY) {
                return Gaze(sin(time * 2.8f) * 0.4f, 0.16f)
            }
            return when (faceState) {
                FaceState.IDLE -> saccadeGaze(time, idleHold = true)
                FaceState.LISTENING -> {
                    val micro = Gaze(sin(time * 0.85f) * 0.07f, -0.05f + sin(time * 0.6f) * 0.03f)
                    val glance = saccadeGaze(time, idleHold = false)
                    Gaze(micro.x + glance.x * 0.18f, micro.y + glance.y * 0.10f)
                }
                FaceState.THINKING -> thinkingGaze(time)
                FaceState.TALKING -> {
                    val glance = saccadeGaze(time, idleHold = false)
                    Gaze(
                        sin(time * 1.6f) * 0.10f + glance.x * 0.22f,
                        0.04f + sin(time * 1.1f) * 0.04f + glance.y * 0.12f,
                    )
                }
            }
        }

        private fun saccadeGaze(time: Float, idleHold: Boolean): Gaze {
            val segment = if (idleHold) 1.55f else 2.05f
            val index = (time / segment).toInt().coerceAtLeast(0)
            val local = time - index * segment
            val from = gazeTarget(index - 1, idleHold)
            val to = gazeTarget(index, idleHold)
            val saccadeDur = 0.11f
            val u = if (local < saccadeDur) {
                val t = (local / saccadeDur).coerceIn(0f, 1f)
                t * t * (3f - 2f * t)
            } else {
                1f
            }
            val driftX = sin(time * 1.7f) * 0.025f
            val driftY = sin(time * 1.3f + 0.8f) * 0.018f
            return Gaze(
                from.x + (to.x - from.x) * u + driftX,
                from.y + (to.y - from.y) * u + driftY,
            )
        }

        private fun gazeTarget(index: Int, idleHold: Boolean): Gaze {
            if (index < 0) return Gaze(0f, 0f)
            val slot = (hash01(index * 13 + 19) * 6f).toInt().coerceIn(0, 5)
            return if (idleHold) {
                when (slot) {
                    0 -> Gaze(0f, 0f)
                    1 -> Gaze(-0.46f, 0.05f)
                    2 -> Gaze(0.42f, -0.06f)
                    3 -> Gaze(0.08f, -0.24f)
                    4 -> Gaze(-0.22f, 0.10f)
                    else -> Gaze(0.24f, 0.02f)
                }
            } else {
                when (slot) {
                    0 -> Gaze(0f, 0f)
                    1 -> Gaze(-0.18f, 0.02f)
                    2 -> Gaze(0.16f, -0.04f)
                    else -> Gaze(0.04f, -0.08f)
                }
            }
        }

        private fun thinkingGaze(time: Float): Gaze {
            val segment = 1.35f
            val index = (time / segment).toInt().coerceAtLeast(0)
            val local = time - index * segment
            val from = thinkingTarget(index - 1)
            val to = thinkingTarget(index)
            val saccadeDur = 0.12f
            val u = if (local < saccadeDur) {
                val t = (local / saccadeDur).coerceIn(0f, 1f)
                t * t * (3f - 2f * t)
            } else {
                1f
            }
            return Gaze(
                from.x + (to.x - from.x) * u + sin(time * 0.9f) * 0.03f,
                from.y + (to.y - from.y) * u,
            )
        }

        private fun thinkingTarget(index: Int): Gaze {
            if (index < 0) return Gaze(0.12f, -0.58f)
            return when ((hash01(index * 23 + 7) * 4f).toInt().coerceIn(0, 3)) {
                0 -> Gaze(0.48f, -0.62f)
                1 -> Gaze(-0.30f, -0.54f)
                2 -> Gaze(0.16f, -0.72f)
                else -> Gaze(0.52f, -0.40f)
            }
        }

        private fun gazeNudge(time: Float, seed: Int): Float = sin(time * 1.4f + seed) * 0.04f
    }
}

class EyePose {
    var open: Float = 0.94f
    var widthScale: Float = 1f
    var heightScale: Float = 1f
    var pupilX: Float = 0f
    var pupilY: Float = 0f
    var smile: Float = 0.16f
    var glow: Float = 1f
    var upperLid: Float = 0.05f
    var lowerLid: Float = 0.07f
    var brow: Float = 0f
    var pupilScale: Float = 1f
    var shiftY: Float = 0f
    var showPupil: Boolean = true
    var blink: Float = 0f
}

data class Gaze(val x: Float, val y: Float)

private class PoseSprings {
    private val open = Spring(0.94f)
    private val widthScale = Spring(1f)
    private val heightScale = Spring(1f)
    private val pupilX = Spring(0f)
    private val pupilY = Spring(0f)
    private val smile = Spring(0.16f)
    private val glow = Spring(1f)
    private val upperLid = Spring(0.05f)
    private val lowerLid = Spring(0.07f)
    private val brow = Spring(0f)
    private val pupilScale = Spring(1f)
    private val shiftY = Spring(0f)

    fun snap(target: EyePose) {
        open.snap(target.open)
        widthScale.snap(target.widthScale)
        heightScale.snap(target.heightScale)
        pupilX.snap(target.pupilX)
        pupilY.snap(target.pupilY)
        smile.snap(target.smile)
        glow.snap(target.glow)
        upperLid.snap(target.upperLid)
        lowerLid.snap(target.lowerLid)
        brow.snap(target.brow)
        pupilScale.snap(target.pupilScale)
        shiftY.snap(target.shiftY)
    }

    fun chase(target: EyePose, dt: Float) {
        open.chase(target.open, dt, omega = 12f)
        widthScale.chase(target.widthScale, dt, omega = 12f)
        heightScale.chase(target.heightScale, dt, omega = 12f)
        pupilX.chase(target.pupilX, dt, omega = 20f)
        pupilY.chase(target.pupilY, dt, omega = 20f)
        smile.chase(target.smile, dt, omega = 11f)
        glow.chase(target.glow, dt, omega = 10f)
        upperLid.chase(target.upperLid, dt, omega = 13f)
        lowerLid.chase(target.lowerLid, dt, omega = 13f)
        brow.chase(target.brow, dt, omega = 12f)
        pupilScale.chase(target.pupilScale, dt, omega = 14f)
        shiftY.chase(target.shiftY, dt, omega = 12f)
    }

    fun write(pose: EyePose) {
        pose.open = open.value
        pose.widthScale = widthScale.value
        pose.heightScale = heightScale.value
        pose.pupilX = pupilX.value
        pose.pupilY = pupilY.value
        pose.smile = smile.value
        pose.glow = glow.value
        pose.upperLid = upperLid.value
        pose.lowerLid = lowerLid.value
        pose.brow = brow.value
        pose.pupilScale = pupilScale.value
        pose.shiftY = shiftY.value
    }
}

private class Spring(initial: Float) {
    var value: Float = initial
        private set
    private var velocity: Float = 0f

    fun snap(target: Float) {
        value = target
        velocity = 0f
    }

    fun chase(target: Float, dt: Float, omega: Float) {
        if (dt <= 0f) return
        val x = value - target
        val decay = exp(-omega * dt)
        val temp = (velocity + omega * x) * dt
        value = target + (x + temp) * decay
        velocity = (velocity - omega * temp) * decay
    }
}
