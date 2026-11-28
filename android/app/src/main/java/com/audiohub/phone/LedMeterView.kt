package com.audiohub.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.sqrt

/** A row of retro LED segments that shows the audio level and adapts to the active theme & corner style. */
class LedMeterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val segments = 20
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var lowColor = context.getColor(R.color.green)
    private var midColor = context.getColor(R.color.amber)
    private var highColor = context.getColor(R.color.red)
    private var offColor = context.getColor(R.color.led_off)
    private var cornerRadiusPx = 0f
    private var shown = 0f

    fun applyStyle(low: Int, mid: Int, high: Int, off: Int, cornerRadiusDp: Float) {
        lowColor = low
        midColor = mid
        highColor = high
        offColor = off
        cornerRadiusPx = cornerRadiusDp * resources.displayMetrics.density
        invalidate()
    }

    /** [raw] is the peak level from 0 to 1. The meter falls back smoothly, like an analog one. */
    fun setLevel(raw: Float) {
        val target = sqrt(raw.coerceIn(0f, 1f)) // square root so quiet sounds still show
        shown = if (target > shown) target else max(target, shown - 0.06f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val gap = 3f * resources.displayMetrics.density
        val segmentWidth = (width - gap * (segments - 1)) / segments
        val lit = (shown * segments + 0.5f).toInt()
        val r = cornerRadiusPx.coerceAtMost(height / 2f)

        for (i in 0 until segments) {
            paint.color = when {
                i >= lit -> offColor
                i < 12 -> lowColor
                i < 17 -> midColor
                else -> highColor
            }
            val x = i * (segmentWidth + gap)
            if (r > 0.5f) {
                rect.set(x, 0f, x + segmentWidth, height.toFloat())
                canvas.drawRoundRect(rect, r, r, paint)
            } else {
                canvas.drawRect(x, 0f, x + segmentWidth, height.toFloat(), paint)
            }
        }
    }
}
