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
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Profoto / Godox Illuminated 10-Cell Xenon Power Matrix (Canvas-drawn native Android View).
 * Tap or smoothly slide across 10 vertical glowing amber cells (10%..100%) with haptic detents.
 */
class PowerMatrixBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var powerPercent: Int = 100
        set(v) {
            val snapped = ((v.coerceIn(10, 100) + 5) / 10 * 10).coerceIn(10, 100)
            if (field != snapped) {
                field = snapped
                invalidate()
            }
        }

    var lockedFullOnOff: Boolean = false
        set(v) {
            if (field != v) {
                field = v
                alpha = if (v) 0.55f else 1f
                invalidate()
            }
        }

    var onPowerChanged: ((newPercent: Int, fromUser: Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#090A0D")
        style = Paint.Style.FILL
    }
    private val wellBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#16FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val unlitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#181A20")
        style = Paint.Style.FILL
    }
    private val unlitBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#12FFFFFF")
        style = Paint.Style.STROKE
        strokeWidth = dp(0.8f)
    }
    private val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val litTopSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55FFF5D6")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }

    private val wellRect = RectF()
    private val cellRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = dp(52f).roundToInt()
        val h = resolveSize(desiredH, heightMeasureSpec)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val strokePad = dp(1f)
        wellRect.set(strokePad, strokePad, w - strokePad, h - strokePad)
        canvas.drawRoundRect(wellRect, dp(14f), dp(14f), wellPaint)
        canvas.drawRoundRect(wellRect, dp(14f), dp(14f), wellBorderPaint)

        val pad = dp(6f)
        val gap = dp(5f)
        val cellCount = 10
        val availW = w - pad * 2f - gap * (cellCount - 1)
        val cellW = availW / cellCount
        val cellTop = pad
        val cellBottom = h - pad
        val cellRadius = dp(6.5f)

        val activeCells = if (lockedFullOnOff) 10 else (powerPercent / 10).coerceIn(1, 10)

        litPaint.shader = LinearGradient(
            0f, cellTop, 0f, cellBottom,
            Color.parseColor("#FFCB60"),
            Color.parseColor("#E38D0C"),
            Shader.TileMode.CLAMP
        )

        for (i in 0 until cellCount) {
            val left = pad + i * (cellW + gap)
            val right = left + cellW
            cellRect.set(left, cellTop, right, cellBottom)
            if (i < activeCells) {
                canvas.drawRoundRect(cellRect, cellRadius, cellRadius, litPaint)
                canvas.drawRoundRect(cellRect, cellRadius, cellRadius, litTopSheenPaint)
            } else {
                canvas.drawRoundRect(cellRect, cellRadius, cellRadius, unlitPaint)
                canvas.drawRoundRect(cellRect, cellRadius, cellRadius, unlitBorderPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || lockedFullOnOff) return false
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
        val pad = dp(6f)
        val span = (width - pad * 2f).coerceAtLeast(1f)
        val ratio = ((x - pad) / span).coerceIn(0f, 1f)
        val pct = (ceil(ratio * 10f).toInt() * 10).coerceIn(10, 100)
        if (pct != powerPercent) {
            powerPercent = pct
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onPowerChanged?.invoke(pct, true)
        }
    }
}
