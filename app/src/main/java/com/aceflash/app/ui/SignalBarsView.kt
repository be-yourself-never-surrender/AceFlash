package com.aceflash.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.roundToInt

/**
 * 4-bar crisp BLE signal strength indicator matching the AI Studio v1.4 Camera list row.
 */
class SignalBarsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var barsCount: Int = 4
        set(value) {
            field = value.coerceIn(1, 4)
            invalidate()
        }

    var highlightMint: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(2.4f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(18f).roundToInt(), dp(14f).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val gap = dp(4.2f)
        val startX = dp(2f)
        val activeColor = if (highlightMint) Color.parseColor("#22D39B") else Color.parseColor("#989AA6")
        val inactiveColor = Color.parseColor("#4D636572")

        for (i in 1..4) {
            val x = startX + (i - 1) * gap
            val barH = dp((i * 2.5f) + 2.5f)
            paint.color = if (i <= barsCount) activeColor else inactiveColor
            canvas.drawLine(x, h - dp(1.5f), x, (h - barH).coerceAtLeast(dp(1.5f)), paint)
        }
    }
}
