package com.blinkbot.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import com.blinkbot.wear.face.EyeMotion
import com.blinkbot.wear.face.EyePose
import com.blinkbot.wear.face.EyelidShape
import com.blinkbot.wear.face.FaceLayout
import com.blinkbot.wear.face.FaceState
import com.blinkbot.wear.face.FaceUiState
import com.blinkbot.wear.face.IrisPalette
import com.blinkbot.wear.face.IrisSwatch
import com.blinkbot.wear.face.Mood
import com.blinkbot.wear.face.RingFade
import com.blinkbot.wear.face.RingMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val FIBER_COUNT = 32
private val FIBER_COS = FloatArray(FIBER_COUNT) { i -> cos(i * (2f * PI.toFloat()) / FIBER_COUNT) }
private val FIBER_SIN = FloatArray(FIBER_COUNT) { i -> sin(i * (2f * PI.toFloat()) / FIBER_COUNT) }

private val PupilColor = Color(IrisPalette.PUPIL)

@Composable
fun EyeFaceCanvas(state: FaceUiState, modifier: Modifier = Modifier) {
    val motion = remember { EyeMotion() }
    val eyeballPath = remember { Path() }
    val lidPath = remember { Path() }
    val paints = remember { FacePaints() }
    val latestState = rememberUpdatedState(state)
    val palette = remember(state.eyeColor) { IrisPalette.from(state.eyeColor) }
    var time by remember { mutableFloatStateOf(0f) }
    var ringFade by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        var elapsed = 0f
        var fade = 0f
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 1f / 60f else (now - last) / 1_000_000_000f
                last = now
                elapsed += dt
                motion.step(dt, elapsed, latestState.value)
                fade = RingFade.step(fade, latestState.value.faceState == FaceState.LISTENING, dt)
                time = elapsed
                ringFade = fade
            }
        }
    }
    val eye = Color(state.eyeColor.argb)
    val dim = if (state.dimmed) 0.45f else 1f
    Canvas(modifier.fillMaxSize()) {
        drawRect(Color.Black)
        val canvas = FaceLayout.sizeOf(size.width, size.height)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val eyeOffset = FaceLayout.eyeCenterOffset(canvas)
        val ring = FaceLayout.ringRadius(canvas)
        val stroke = FaceLayout.ringStroke(canvas)

        paints.sync(palette)
        val eyeArgb = (state.eyeColor.argb and 0xFFFFFFFF).toInt()
        if (ringFade > 0.01f) {
            val ringFrame = RingMotion.frame(FaceState.LISTENING, time, state.inputLevel)
            drawIntoCanvas { native ->
                paints.drawListeningRing(native.nativeCanvas, cx, cy, ring, stroke, eyeArgb, ringFrame, dim * ringFade)
            }
        }
        val innerRing = FaceLayout.innerRingRadius(canvas)
        val innerStroke = FaceLayout.innerRingStroke(canvas)
        state.timer?.let { timer ->
            drawIntoCanvas { native ->
                paints.drawArc(native.nativeCanvas, cx, cy, innerRing, innerStroke, eyeArgb, -90f, 360f, 0.28f * dim)
                paints.drawArc(native.nativeCanvas, cx, cy, innerRing, innerStroke, eyeArgb, -90f, 360f * timer.progress, 0.95f * dim)
            }
        }

        val eyeY = cy + FaceLayout.eyeCenterYOffset(canvas) + motion.verticalShift * canvas
        val voicePeak = when (state.faceState) {
            FaceState.LISTENING -> state.inputLevel
            FaceState.TALKING -> state.outputLevel
            else -> 0f
        }
        val dilateBoost = when {
            state.mood == Mood.EXCITED || state.mood == Mood.SURPRISED -> 0.10f
            state.faceState == FaceState.LISTENING -> 0.08f
            else -> 0f
        }
        drawCreatureEye(
            cx = cx - eyeOffset,
            cy = eyeY + motion.left.shiftY * canvas,
            canvas = canvas,
            palette = palette,
            pose = motion.left,
            left = true,
            dim = dim,
            eyeballPath = eyeballPath,
            lidPath = lidPath,
            spooky = state.mood == Mood.SPOOKY,
            time = time,
            voicePeak = voicePeak,
            dilateBoost = dilateBoost,
            paints = paints,
        )
        drawCreatureEye(
            cx = cx + eyeOffset,
            cy = eyeY + motion.right.shiftY * canvas,
            canvas = canvas,
            palette = palette,
            pose = motion.right,
            left = false,
            dim = dim,
            eyeballPath = eyeballPath,
            lidPath = lidPath,
            spooky = state.mood == Mood.SPOOKY,
            time = time,
            voicePeak = voicePeak,
            dilateBoost = dilateBoost,
            paints = paints,
        )

        if (state.faceState == FaceState.THINKING) {
            drawThinkingDots(cx, cy + canvas * FaceLayout.THINKING_Y, canvas, eye, time, dim)
        }
        if (state.faceState == FaceState.TALKING) {
            drawWaveform(
                cx = cx,
                cy = cy + canvas * FaceLayout.WAVEFORM_Y,
                width = canvas * FaceLayout.WAVEFORM_WIDTH,
                canvas = canvas,
                color = eye,
                level = state.outputLevel,
                time = time,
                dim = dim,
            )
        }
        if (state.holdProgress > 0f) {
            drawIntoCanvas { native ->
                paints.drawArc(
                    native.nativeCanvas,
                    cx,
                    cy,
                    innerRing,
                    innerStroke,
                    eyeArgb,
                    -90f,
                    360f * state.holdProgress,
                    0.88f * dim,
                )
            }
        }
    }
}

private fun DrawScope.drawCreatureEye(
    cx: Float,
    cy: Float,
    canvas: Float,
    palette: IrisSwatch,
    pose: EyePose,
    left: Boolean,
    dim: Float,
    eyeballPath: Path,
    lidPath: Path,
    spooky: Boolean,
    time: Float,
    voicePeak: Float,
    dilateBoost: Float,
    paints: FacePaints,
) {
    val rx = FaceLayout.eyeRadiusX(canvas) * pose.widthScale
    val ry = FaceLayout.eyeRadiusY(canvas) * pose.heightScale
    val glowPulse = if (spooky) 0.82f + 0.18f * absSin(time * 16.5f) else 1f
    eyeballPath.reset()
    eyeballPath.addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry))
    clipPath(eyeballPath) {
        drawIntoCanvas { native ->
            paints.drawSclera(native.nativeCanvas, cx, cy, rx, ry, left, dim)
        }
        drawCreatureIris(
            cx = cx,
            cy = cy,
            rx = rx,
            ry = ry,
            palette = palette,
            pose = pose,
            dim = dim * glowPulse,
            voicePeak = voicePeak,
            dilateBoost = dilateBoost,
            paints = paints,
        )
        drawIntoCanvas { native ->
            paints.drawSocket(native.nativeCanvas, cx - rx, cy - ry, rx * 2f, ry * 0.56f, dim)
        }
        drawCreatureCatchlights(cx, cy, rx, ry, pose, dim, paints)
        drawBlackEyelids(
            cx = cx,
            cy = cy,
            rx = rx,
            ry = ry,
            canvas = canvas,
            pose = pose,
            lidPath = lidPath,
            dim = dim,
            paints = paints,
        )
    }
}

private fun DrawScope.drawCreatureIris(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    palette: IrisSwatch,
    pose: EyePose,
    dim: Float,
    voicePeak: Float,
    dilateBoost: Float,
    paints: FacePaints,
) {
    val gazeX = pose.pupilX * rx * 0.28f
    val gazeY = pose.pupilY * ry * 0.22f
    val irisCx = cx + gazeX
    val irisCy = cy + gazeY
    val irisRx = rx * 0.68f
    val irisRy = irisRx * 1.06f
    val limbal = Color(palette.limbalRing).copy(alpha = dim)
    val deep = Color(palette.irisDeep).copy(alpha = dim)
    val bounce = Color(palette.irisBounce).copy(alpha = dim)

    drawOval(
        color = limbal,
        topLeft = Offset(irisCx - irisRx, irisCy - irisRy),
        size = Size(irisRx * 2f, irisRy * 2f),
    )
    val innerRx = irisRx * 0.90f
    val innerRy = irisRy * 0.90f
    drawIntoCanvas { native ->
        paints.drawIrisShade(native.nativeCanvas, irisCx, irisCy, innerRx, innerRy, dim)
        paints.drawIrisBounce(
            canvas = native.nativeCanvas,
            cx = irisCx,
            cy = irisCy + irisRy * 0.38f,
            radius = irisRx * 0.62f,
            ovalLeft = irisCx - irisRx * 0.78f,
            ovalTop = irisCy + irisRy * 0.02f,
            ovalWidth = irisRx * 1.56f,
            ovalHeight = irisRy * 0.86f,
            dim = dim,
        )
    }

    val pupilDilate = (pose.pupilScale + dilateBoost).coerceIn(0.78f, 1.38f) *
        (1f + voicePeak.coerceIn(0f, 1f) * 0.12f)
    val pupilR = irisRx * 0.52f * pupilDilate
    val fiberInner = pupilR * 1.02f
    val fiberOuter = innerRx * 0.96f
    for (i in 0 until FIBER_COUNT) {
        val fiber = if (i % 2 == 0) bounce else deep
        val alpha = if (i % 2 == 0) 0.30f else 0.20f
        drawLine(
            color = fiber.copy(alpha = alpha * dim),
            start = Offset(irisCx + FIBER_COS[i] * fiberInner, irisCy + FIBER_SIN[i] * fiberInner * 1.06f),
            end = Offset(irisCx + FIBER_COS[i] * fiberOuter, irisCy + FIBER_SIN[i] * fiberOuter * 1.06f),
            strokeWidth = irisRx * 0.016f,
            cap = StrokeCap.Round,
        )
    }

    drawCircle(
        color = PupilColor.copy(alpha = dim),
        radius = pupilR,
        center = Offset(irisCx, irisCy),
    )
}

private fun DrawScope.drawCreatureCatchlights(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    pose: EyePose,
    dim: Float,
    paints: FacePaints,
) {
    val gazeX = pose.pupilX * rx * 0.28f
    val gazeY = pose.pupilY * ry * 0.22f
    val irisCx = cx + gazeX
    val irisCy = cy + gazeY
    val irisRx = rx * 0.68f
    val irisRy = irisRx * 1.06f
    rotate(degrees = -22f, pivot = Offset(irisCx - irisRx * 0.18f, irisCy - irisRy * 0.16f)) {
        drawOval(
            color = Color.White.copy(alpha = 0.96f * dim),
            topLeft = Offset(irisCx - irisRx * 0.34f, irisCy - irisRy * 0.30f),
            size = Size(irisRx * 0.28f, irisRy * 0.18f),
        )
    }
    drawCircle(
        color = Color.White.copy(alpha = 0.55f * dim),
        radius = irisRx * 0.045f,
        center = Offset(irisCx + irisRx * 0.28f, irisCy + irisRy * 0.26f),
    )
    drawIntoCanvas { native ->
        paints.drawOvalArc(
            native.nativeCanvas,
            cx - rx * 0.72f,
            cy - ry * 0.86f,
            rx * 1.44f,
            ry * 0.70f,
            rx * 0.06f,
            0xFFFFFFFF.toInt(),
            200f,
            90f,
            0.10f * dim,
        )
    }
}

private fun DrawScope.drawBlackEyelids(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    canvas: Float,
    pose: EyePose,
    lidPath: Path,
    dim: Float,
    paints: FacePaints,
) {
    val lids = EyelidShape.fromPose(pose)
    val upperCover = lids.upperCover
    val lowerCover = lids.lowerCover
    val tilt = lids.tiltDegrees
    val feather = (canvas * 0.026f).coerceIn(8f, 12f)

    if (upperCover > 0.02f) {
        rotate(degrees = tilt, pivot = Offset(cx, cy)) {
            val lidBottom = cy - ry + upperCover * (ry * 2.05f)
            lidPath.reset()
            lidPath.moveTo(cx - rx * 1.15f, cy - ry * 1.25f)
            lidPath.lineTo(cx + rx * 1.15f, cy - ry * 1.25f)
            lidPath.lineTo(cx + rx * 1.15f, lidBottom - ry * 0.08f)
            lidPath.quadraticTo(cx, lidBottom + ry * 0.16f, cx - rx * 1.15f, lidBottom - ry * 0.08f)
            lidPath.close()
            drawPath(lidPath, Color.Black.copy(alpha = dim.coerceAtMost(1f)))
            drawIntoCanvas { native ->
                paints.drawUpperFeather(native.nativeCanvas, cx - rx, lidBottom, rx * 2f, feather, dim)
            }
        }
    }

    if (lowerCover > 0.04f) {
        val lidTop = cy + ry - lowerCover * (ry * 1.55f)
        lidPath.reset()
        lidPath.moveTo(cx - rx * 1.15f, cy + ry * 1.25f)
        lidPath.lineTo(cx + rx * 1.15f, cy + ry * 1.25f)
        lidPath.lineTo(cx + rx * 1.15f, lidTop + ry * 0.06f)
        lidPath.quadraticTo(cx, lidTop - ry * lids.smileCurve, cx - rx * 1.15f, lidTop + ry * 0.06f)
        lidPath.close()
        drawPath(lidPath, Color.Black.copy(alpha = dim.coerceAtMost(1f)))
        drawIntoCanvas { native ->
            paints.drawLowerFeather(native.nativeCanvas, cx - rx, lidTop - feather, rx * 2f, feather, dim)
        }
    }
}

private fun DrawScope.drawThinkingDots(cx: Float, cy: Float, canvas: Float, color: Color, time: Float, dim: Float) {
    val gap = canvas * FaceLayout.THINKING_DOT_GAP
    for (i in 0 until 3) {
        val pulse = 0.55f + 0.45f * (0.5f + 0.5f * sin(time * 4f - i * 0.7f))
        val bob = sin(time * 3.2f - i * 0.8f) * canvas * 0.006f
        drawCircle(
            color = color.copy(alpha = pulse * dim),
            radius = canvas * FaceLayout.THINKING_DOT_RADIUS * (0.86f + pulse * 0.14f),
            center = Offset(cx + (i - 1) * gap, cy + bob),
        )
    }
}

private fun DrawScope.drawWaveform(
    cx: Float,
    cy: Float,
    width: Float,
    canvas: Float,
    color: Color,
    level: Float,
    time: Float,
    dim: Float,
) {
    val bars = 15
    val amp = canvas * (0.018f + level.coerceIn(0f, 1f) * 0.045f)
    for (i in 0 until bars) {
        val x = cx - width / 2f + i * (width / (bars - 1))
        val h = amp * (0.35f + 0.65f * absSin(time * 9f + i * 0.55f))
        drawLine(
            color = color.copy(alpha = dim),
            start = Offset(x, cy - h),
            end = Offset(x, cy + h),
            strokeWidth = canvas * 0.012f,
            cap = StrokeCap.Round,
        )
    }
}


private fun absSin(v: Float): Float = kotlin.math.abs(sin(v))
