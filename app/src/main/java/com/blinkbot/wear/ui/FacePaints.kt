package com.blinkbot.wear.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.blinkbot.wear.face.IrisPalette
import com.blinkbot.wear.face.IrisSwatch
import com.blinkbot.wear.face.RingMotion
import kotlin.math.max

/**
 * Eye and bezel paints allocated once. Gradients are positioned with a matrix
 * so a frame does not create a Brush, Shader, or color list.
 */
class FacePaints {
    private val matrix = Matrix()
    private val rect = RectF()
    private val scleraPaint = fillPaint(scleraShader())
    private val irisPaint = fillPaint(null)
    private val bouncePaint = fillPaint(null)
    private val socketPaint = fillPaint(verticalShader(0x73000000.toInt(), 0x2E000000, 0x00000000))
    private val upperFeatherPaint = fillPaint(fadeShader(0x8C000000.toInt(), 0x00000000))
    private val lowerFeatherPaint = fillPaint(fadeShader(0x00000000, 0x80000000.toInt()))
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var irisKey = Long.MIN_VALUE

    fun sync(palette: IrisSwatch) {
        if (palette.irisMid == irisKey) return
        irisKey = palette.irisMid
        irisPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            1f,
            intArrayOf(argb(palette.irisDeep), argb(palette.irisMid), argb(palette.irisBounce)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        bouncePaint.shader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(argb(palette.irisBounce, 0.62f), argb(palette.irisBounce, 0.22f), 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    fun drawSclera(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, left: Boolean, dim: Float) {
        val radius = max(rx, ry) * 1.02f
        val inward = if (left) rx * 0.08f else -rx * 0.08f
        placeRadial(scleraPaint.shader, cx + inward, cy + ry * 0.10f, radius)
        scleraPaint.alpha = alpha(dim)
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(rect, scleraPaint)
    }

    fun drawIrisShade(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, dim: Float) {
        placeLinear(irisPaint.shader, cx - rx, cy - ry, rx * 2f, ry * 2f)
        irisPaint.alpha = alpha(dim)
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(rect, irisPaint)
    }

    fun drawIrisBounce(canvas: Canvas, cx: Float, cy: Float, radius: Float, ovalLeft: Float, ovalTop: Float, ovalWidth: Float, ovalHeight: Float, dim: Float) {
        placeRadial(bouncePaint.shader, cx, cy, radius)
        bouncePaint.alpha = alpha(dim)
        rect.set(ovalLeft, ovalTop, ovalLeft + ovalWidth, ovalTop + ovalHeight)
        canvas.drawOval(rect, bouncePaint)
    }

    fun drawSocket(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, dim: Float) {
        placeLinear(socketPaint.shader, left, top, width, height)
        socketPaint.alpha = alpha(dim)
        rect.set(left, top, left + width, top + height)
        canvas.drawRect(rect, socketPaint)
    }

    fun drawUpperFeather(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, dim: Float) {
        placeLinear(upperFeatherPaint.shader, left, top, width, height)
        upperFeatherPaint.alpha = alpha(dim)
        rect.set(left, top, left + width, top + height)
        canvas.drawRect(rect, upperFeatherPaint)
    }

    fun drawLowerFeather(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, dim: Float) {
        placeLinear(lowerFeatherPaint.shader, left, top, width, height)
        lowerFeatherPaint.alpha = alpha(dim)
        rect.set(left, top, left + width, top + height)
        canvas.drawRect(rect, lowerFeatherPaint)
    }

    fun drawListeningRing(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        stroke: Float,
        color: Int,
        frame: RingMotion.Frame,
        dim: Float,
    ) {
        if (!frame.visible) return
        val width = stroke * (1f + frame.pulse)
        strokePaint.strokeWidth = width
        strokePaint.color = color
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        strokePaint.alpha = alpha(frame.baseAlpha * dim)
        canvas.drawCircle(cx, cy, radius, strokePaint)
        strokePaint.alpha = alpha(frame.sweepAlpha * 0.40f * dim)
        canvas.drawArc(rect, frame.rotationDeg - frame.tailDegrees, frame.sweepDegrees + frame.tailDegrees, false, strokePaint)
        strokePaint.alpha = alpha(frame.sweepAlpha * dim)
        canvas.drawArc(rect, frame.rotationDeg, frame.sweepDegrees, false, strokePaint)
    }

    fun drawOvalArc(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        stroke: Float,
        color: Int,
        startAngle: Float,
        sweepAngle: Float,
        alpha: Float,
    ) {
        if (sweepAngle <= 0f || alpha <= 0f) return
        strokePaint.strokeWidth = stroke
        strokePaint.color = color
        strokePaint.alpha = alpha(alpha)
        rect.set(left, top, left + width, top + height)
        canvas.drawArc(rect, startAngle, sweepAngle, false, strokePaint)
    }

    fun drawArc(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        stroke: Float,
        color: Int,
        startAngle: Float,
        sweepAngle: Float,
        alpha: Float,
    ) {
        if (sweepAngle <= 0f || alpha <= 0f) return
        strokePaint.strokeWidth = stroke
        strokePaint.color = color
        strokePaint.alpha = alpha(alpha)
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(rect, startAngle, sweepAngle, false, strokePaint)
    }

    private fun placeRadial(shader: Shader?, cx: Float, cy: Float, radius: Float) {
        val safe = radius.coerceAtLeast(1f)
        matrix.setScale(safe, safe)
        matrix.postTranslate(cx, cy)
        shader?.setLocalMatrix(matrix)
    }

    private fun placeLinear(shader: Shader?, left: Float, top: Float, width: Float, height: Float) {
        matrix.setScale(width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        matrix.postTranslate(left, top)
        shader?.setLocalMatrix(matrix)
    }

    private fun alpha(value: Float): Int = (value.coerceIn(0f, 1f) * 255f).toInt()

    companion object {
        private fun fillPaint(shader: Shader?): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            this.shader = shader
        }

        private fun scleraShader(): Shader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                argb(IrisPalette.SCLERA_CENTER),
                argb(IrisPalette.SCLERA_DOME),
                argb(IrisPalette.SCLERA_MID),
                argb(IrisPalette.SCLERA_EDGE),
                argb(IrisPalette.SCLERA_RIM),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 0.90f, 1f),
            Shader.TileMode.CLAMP,
        )

        private fun fadeShader(start: Int, end: Int): Shader = LinearGradient(
            0f,
            0f,
            0f,
            1f,
            intArrayOf(start, end),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )

        private fun verticalShader(start: Int, mid: Int, end: Int): Shader = LinearGradient(
            0f,
            0f,
            0f,
            1f,
            intArrayOf(start, mid, end),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )

        private fun argb(color: Long, alpha: Float = 1f): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            return (a shl 24) or (color and 0xFFFFFF).toInt()
        }
    }
}
