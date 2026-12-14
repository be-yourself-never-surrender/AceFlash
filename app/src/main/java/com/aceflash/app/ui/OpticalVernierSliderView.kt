package com.aceflash.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Leica / Profoto Precision Vernier Optical Scrubber (Canvas-drawn native Android View).
 * Recessed anodized trough, 25 calibrated Vernier tick marks, warm amber pulse-width wash,
 * machined knurled 3-bar thumb cap, and crisp CLOCK_TICK haptic detents on every step.
 */
class OpticalVernierSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var minValue: Int = 30
        set(value) {
            field = value
            invalidate()
        }

    var maxValue: Int = 1200
        set(value) {
            field = value
            invalidate()
        }

    var stepSize: Int = 10
        set(value) {
            field = value.coerceAtLeast(1)
        }

    var value: Int = 240
        set(v) {
            val snapped = snapValue(v)
            if (field != snapped) {
                field = snapped
                invalidate()
            }
        }

    var onValueChanged: ((newValue: Int, fromUser: Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val troughPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#090A0D")
        style = Paint.Style.FILL
    }
    private val troughBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#16FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(1.5f)
    }
    private val thumbBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#24FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val knurlSidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8C989AA6")
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(1.5f)
    }
    private val knurlCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5A524")
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(2f)
    }

    private val rect = RectF()
    private val fillRect = RectF()
    private val thumbRect = RectF()

    private var lastWidth = 0
    private var lastHeight = 0

    private fun snapValue(raw: Int): Int {
        val clamped = raw.coerceIn(minValue, maxValue)
        val steps = ((clamped - minValue).toFloat() / stepSize).roundToInt()
        return (minValue + steps * stepSize).coerceIn(minValue, maxValue)
    }

    private fun fraction(): Float {
        val range = (maxValue - minValue).coerceAtLeast(1)
        return ((value - minValue).toFloat() / range).coerceIn(0f, 1f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = dp(48f).roundToInt()
        val h = resolveSize(desiredH, heightMeasureSpec)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pad = dp(1f)
        val radius = dp(14f)
        rect.set(pad, pad, w - pad, h - pad)

        // 1. Recessed machined trough
        canvas.drawRoundRect(rect, radius, radius, troughPaint)
        canvas.drawRoundRect(rect, radius, radius, troughBorderPaint)

        val frac = fraction()
        val inset = dp(3.5f)
        val innerLeft = inset
        val innerRight = w - inset
        val fillRight = innerLeft + (innerRight - innerLeft) * frac.coerceAtLeast(0.05f)

        // 2. Luminous pulse-width amber fill
        fillRect.set(innerLeft, inset, fillRight, h - inset)
        fillPaint.shader = LinearGradient(
            innerLeft, 0f, fillRight, 0f,
            Color.parseColor("#14F5A524"),
            Color.parseColor("#3DF5A524"),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(fillRect, dp(10.5f), dp(10.5f), fillPaint)

        // 3. 25 calibrated Vernier tick marks
        val tickPadX = dp(16f)
        val tickSpan = (w - tickPadX * 2f).coerceAtLeast(1f)
        val cy = h / 2f
        val tickCount = 25
        for (i in 0 until tickCount) {
            val tFrac = i.toFloat() / (tickCount - 1)
            val tx = tickPadX + tickSpan * tFrac
            val isMajor = (i % 6 == 0)
            val isMid = (i % 3 == 0 && !isMajor)
            val halfH = when {
                isMajor -> dp(9f)
                isMid -> dp(5.5f)
                else -> dp(3f)
            }
            val lit = tFrac <= frac + 0.005f
            tickPaint.color = when {
                lit && isMajor -> Color.parseColor("#F5A524")
                lit -> Color.parseColor("#99F5A524")
                isMajor -> Color.parseColor("#73636572")
                else -> Color.parseColor("#38636572")
            }
            canvas.drawLine(tx, cy - halfH, tx, cy + halfH, tickPaint)
        }

        // 4. Machined knurled thumb slider cap
        val thumbW = dp(22f)
        val thumbPadY = dp(5f)
        val minCenterX = dp(16f)
        val maxCenterX = w - dp(16f)
        val thumbCx = (minCenterX + (maxCenterX - minCenterX) * frac).coerceIn(minCenterX, maxCenterX)
        thumbRect.set(thumbCx - thumbW / 2f, thumbPadY, thumbCx + thumbW / 2f, h - thumbPadY)

        if (width != lastWidth || height != lastHeight || thumbBgPaint.shader == null) {
            lastWidth = width
            lastHeight = height
            thumbBgPaint.shader = LinearGradient(
                0f, thumbPadY, 0f, h - thumbPadY,
                Color.parseColor("#343844"),
                Color.parseColor("#23252E"),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(thumbRect, dp(8f), dp(8f), thumbBgPaint)
        canvas.drawRoundRect(thumbRect, dp(8f), dp(8f), thumbBorderPaint)

        // 3 vertical knurling bars (side subtle + center glowing amber)
        val barOffset = dp(4.5f)
        canvas.drawLine(thumbCx - barOffset, cy - dp(6.5f), thumbCx - barOffset, cy + dp(6.5f), knurlSidePaint)
        canvas.drawLine(thumbCx, cy - dp(8.5f), thumbCx, cy + dp(8.5f), knurlCenterPaint)
        canvas.drawLine(thumbCx + barOffset, cy - dp(6.5f), thumbCx + barOffset, cy + dp(6.5f), knurlSidePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouchX(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouchX(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFromTouchX(x: Float) {
        val pad = dp(16f)
        val span = (width - pad * 2f).coerceAtLeast(1f)
        val ratio = ((x - pad) / span).coerceIn(0f, 1f)
        val raw = (minValue + ratio * (maxValue - minValue)).roundToInt()
        val snapped = snapValue(raw)
        if (snapped != value) {
            value = snapped
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onValueChanged?.invoke(snapped, true)
        }
    }
}
